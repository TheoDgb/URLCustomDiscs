package com.urlcustomdiscs.remote;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscNames;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.pack.PublishedPack;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * API mode: keeps the API's packs in line with this server's discs.
 *
 * <p>Every exchange with the API runs on one background thread, one after the other: the API accepts one
 * job per server at a time, and each job carries the <b>complete</b> disc list (plus the audio of the disc
 * being created), so the API's packs always end up matching the last list sent, even after a lost request.
 *
 * <p>A creation only saves the disc once the API has its audio: the id and slot are reserved first
 * ({@link DiscService#reserve}), sent to the API, then used to save the disc.
 */
public final class ApiSync {

    /** Receives the Bedrock pack downloaded from the API. */
    public interface BedrockSink {
        /** Version currently loaded here, -1 if none. */
        int currentVersion();

        /** {@code file} is a downloaded pack, now owned by the sink. Called on the API thread. */
        void accept(Path file, int version, int discCount);
    }

    private static final long POLL_MILLIS = 1000;
    private static final long JOB_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(15);
    private static final long[] RETRY_DELAYS_SECONDS = {30, 60, 120, 300, 600};

    private final ApiClient client;
    private final Supplier<String> apiUrl;
    private final DiscService discs;
    private final Executor mainThread;
    private final Path stateFile;
    private final Path tempDir;
    private final boolean bedrock;
    private final boolean legacyPack;
    private final BedrockSink bedrockSink;
    private final Consumer<PublishedPack> javaPublisher;
    private final Logger logger;
    private final ScheduledExecutorService executor;

    // Only touched on the API thread.
    private ApiState state = ApiState.EMPTY;
    private boolean connected;
    private int failedSyncs;

    private volatile boolean syncQueued;
    private volatile JsonObject limits;

    /**
     * @param bedrock     ask the API for a Bedrock pack too.
     * @param bedrockSink receives it; null when nobody on this server uses it.
     */
    public ApiSync(ApiClient client, Supplier<String> apiUrl, DiscService discs, Executor mainThread, Path stateFile,
                   Path tempDir, boolean bedrock, BedrockSink bedrockSink, Consumer<PublishedPack> javaPublisher, Logger logger) {
        this(client, apiUrl, discs, mainThread, stateFile, tempDir, bedrock, false, bedrockSink, javaPublisher, logger);
    }

    /** @param legacyPack the server runs Minecraft 1.21 to 1.21.3: its Java pack needs the legacy overlay. */
    public ApiSync(ApiClient client, Supplier<String> apiUrl, DiscService discs, Executor mainThread, Path stateFile,
                   Path tempDir, boolean bedrock, boolean legacyPack, BedrockSink bedrockSink,
                   Consumer<PublishedPack> javaPublisher, Logger logger) {
        this.legacyPack = legacyPack;
        this.client = client;
        this.apiUrl = apiUrl;
        this.discs = discs;
        this.mainThread = mainThread;
        this.stateFile = stateFile;
        this.tempDir = tempDir;
        this.bedrock = bedrock;
        this.bedrockSink = bedrockSink;
        this.javaPublisher = javaPublisher;
        this.logger = logger;
        ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "URLCustomDiscs-api");
            thread.setDaemon(true);
            return thread;
        });
        pool.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        this.executor = pool;
    }

    /** Connects (registering the first time), publishes the current packs, then syncs if the discs changed meanwhile. */
    public void start() {
        executor.execute(() -> {
            try {
                state = ApiState.load(stateFile);
            } catch (IOException e) {
                logger.error("Could not read {}: {}. A new registration will be made.", stateFile, e.getMessage());
            }
            startup();
        });
    }

    private void startup() {
        try {
            JsonObject me = connect();
            logger.info("Connected to the URLCustomDiscs API ({}): plan {}, up to {} discs.", apiUrl.get(),
                    me.get("plan").getAsString(), limits.get("maxDiscs").getAsInt());
            applyPacks(me, null);
            Desired desired = onMainThread(() -> desired(null, null, null));
            boolean neverSynced = me.get("java").isJsonNull();
            if (desired.entries().isEmpty() && neverSynced) {
                return; // nothing to build yet
            }
            boolean missingPack = neverSynced || (bedrock && me.get("bedrock").isJsonNull());
            if (missingPack || !stateHash(desired).equals(state.syncedState())) {
                requestSync();
            }
        } catch (ApiError e) {
            logger.warn("Could not reach the URLCustomDiscs API at {}: {}. Retrying in a minute.", apiUrl.get(), e.getMessage());
            executor.schedule(this::startup, 1, TimeUnit.MINUTES);
        }
    }

    /** This server's plan, limits, membership and Ko-fi link code (GET /v3/servers/me), asked on the API thread. */
    public CompletableFuture<JsonObject> status() {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                future.complete(connect());
            } catch (ApiError e) {
                future.completeExceptionally(new CompletionException(e));
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /** Moves this server's Ko-fi memberships to the server whose code is {@code linkCode}, on the API thread. */
    public CompletableFuture<JsonObject> movePremium(String linkCode) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                connect();
                future.complete(client.movePremium(state.token(), linkCode));
            } catch (ApiError e) {
                future.completeExceptionally(new CompletionException(e));
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /** Links the Ko-fi membership paid with {@code email} to this server, on the API thread. */
    public CompletableFuture<JsonObject> linkKofi(String email) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                connect();
                future.complete(client.linkKofi(state.token(), email));
            } catch (ApiError e) {
                future.completeExceptionally(new CompletionException(e));
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /**
     * Refuses a file over the plan's audio size before sending it. The API refuses it too, but as soon as it reads
     * the size, while the file is still being sent: the connection breaks and the answer is lost, which looked like
     * "API unreachable" (big WAV files).
     */
    private void checkUploadSize(Path file) throws ApiError {
        JsonObject current = limits;
        if (current == null || !current.has("maxAudioMegabytes")) {
            return;
        }
        long maxMegabytes = current.get("maxAudioMegabytes").getAsLong();
        long size;
        try {
            size = Files.size(file);
        } catch (IOException e) {
            throw new ApiError("LOCAL_FILE", "Cannot read " + file.getFileName() + ": " + e.getMessage(), null);
        }
        if (size > maxMegabytes * 1024 * 1024) {
            JsonObject details = new JsonObject();
            details.addProperty("maxMegabytes", maxMegabytes);
            throw new ApiError("AUDIO_TOO_LARGE", "The audio file is larger than " + maxMegabytes + " MB.", details);
        }
    }

    /** Limits of this server's plan (maxDiscs...), once connected. */
    public JsonObject limits() {
        return limits;
    }

    /** Rebuilds the API's packs from the current disc list (after a rename or a deletion). Merged with a waiting one. */
    public void requestSync() {
        if (syncQueued) {
            return;
        }
        syncQueued = true;
        executor.execute(this::sync);
    }

    private void sync() {
        syncQueued = false;
        try {
            Desired desired = onMainThread(() -> desired(null, null, null));
            JsonObject result = runJob(desired, null, value -> { });
            applyPacks(result, desired);
            failedSyncs = 0;
        } catch (ApiError e) {
            long delay = RETRY_DELAYS_SECONDS[Math.min(failedSyncs, RETRY_DELAYS_SECONDS.length - 1)];
            failedSyncs++;
            logger.warn("Could not update the discs on the API ({}: {}). Retrying in {} s.", e.code(), e.getMessage(), delay);
            executor.schedule(this::requestSync, delay, TimeUnit.SECONDS);
        } catch (RuntimeException e) {
            logger.error("Unexpected error while updating the discs on the API.", e);
        }
    }

    /** {@link DiscCreator#createFromFile} / {@link DiscCreator#createFromUrl}, through the API. Exactly one of file and url. */
    CompletableFuture<DiscCreator.CreationResult> create(String name, AudioMode mode, Path file, URI url, UUID creator,
                                                         IntConsumer onQueued) {
        CompletableFuture<DiscCreator.CreationResult> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                future.complete(runCreate(name, mode, file, url, creator, onQueued));
            } catch (ApiError | DiscException e) {
                future.completeExceptionally(new CompletionException(e));
            } catch (CompletionException e) {
                future.completeExceptionally(e);
            } catch (RuntimeException e) {
                future.completeExceptionally(new CompletionException(e));
            }
        });
        return future;
    }

    private DiscCreator.CreationResult runCreate(String rawName, AudioMode mode, Path file, URI url, UUID creator,
                                                 IntConsumer onQueued) throws ApiError, DiscException {
        String name = DiscNames.clean(rawName).orElseThrow(() -> new DiscException(DiscException.Reason.INVALID_NAME));
        Reserved reserved = onMainThread(() -> {
            try {
                DiscService.Reservation reservation = discs.reserve(name);
                return new Reserved(reservation, desired(reservation, name, mode));
            } catch (DiscException e) {
                throw new CompletionException(e);
            }
        });

        connect();
        JsonObject audio = new JsonObject();
        audio.addProperty("disc", reserved.reservation().id());
        audio.addProperty("mode", mode.name().toLowerCase(Locale.ROOT));
        if (file != null) {
            checkUploadSize(file);
            audio.addProperty("upload", client.upload(state.token(), file));
        } else {
            audio.addProperty("url", url.toString());
        }
        JsonObject result = runJob(reserved.desired(), audio, onQueued);
        double duration = result.getAsJsonObject("audio").get("durationSeconds").getAsDouble();

        DiscService.SaveResult saved = onMainThread(() -> {
            try {
                return discs.createOrReplace(name, mode, duration, DiscStatus.READY, creator, reserved.reservation());
            } catch (DiscException e) {
                throw new CompletionException(e);
            }
        });
        if (!saved.disc().id().equals(reserved.reservation().id())) {
            // Another change took the reserved id or slot meanwhile: the API has the audio under the old id.
            logger.warn("Disc {} was saved under another id than the one sent to the API; recreate it if it stays silent.", name);
        }
        applyPacks(result, reserved.desired());
        return new DiscCreator.CreationResult(saved.disc(), saved.replaced(),
                reserved.desired().entries().size() - result.getAsJsonArray("missingAudio").size());
    }

    private record Reserved(DiscService.Reservation reservation, Desired desired) {
    }

    /** A job's disc list. */
    private record Desired(List<Entry> entries) {
    }

    private record Entry(String id, String name, int slot, AudioMode mode) {
    }

    /**
     * The discs the packs must contain: every ready disc, plus the disc being created
     * ({@code reservation} with {@code name} and {@code mode}), which replaces the disc it overwrites. Main thread.
     */
    private Desired desired(DiscService.Reservation reservation, String name, AudioMode mode) {
        List<Entry> entries = new ArrayList<>();
        for (Disc disc : discs.all()) {
            if (reservation != null && reservation.replaces() && disc.id().equals(reservation.id())) {
                entries.add(new Entry(disc.id(), name, disc.slot(), mode));
            } else if (disc.status() == DiscStatus.READY) {
                entries.add(new Entry(disc.id(), disc.displayName(), disc.slot(), disc.mode()));
            }
        }
        if (reservation != null && !reservation.replaces()) {
            entries.add(new Entry(reservation.id(), name, reservation.slot(), mode));
        }
        entries.sort(Comparator.comparingInt(Entry::slot));
        return new Desired(List.copyOf(entries));
    }

    /** Fingerprint of a disc list and the Bedrock choice, remembered after each successful job. */
    private String stateHash(Desired desired) {
        StringBuilder text = new StringBuilder("bedrock=").append(bedrock).append('\n');
        if (legacyPack) {
            // Only when set: the fingerprint of every other server stays the same, so they do not resync.
            text.append("legacy=true\n");
        }
        for (Entry entry : desired.entries()) {
            text.append(entry.slot()).append('\t').append(entry.id()).append('\t').append(entry.name())
                    .append('\t').append(entry.mode().id()).append('\n');
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    // ---- API exchanges (API thread) ----

    /** Registers if needed, then reads this server's plan and packs. */
    private JsonObject connect() throws ApiError {
        if (state.token().isEmpty() || !state.apiUrl().equals(apiUrl.get())) {
            register();
        }
        JsonObject me;
        try {
            me = client.me(state.token());
        } catch (ApiError e) {
            if (!"INVALID_TOKEN".equals(e.code())) {
                throw e;
            }
            logger.warn("The API no longer knows this server (unused for months?). Registering again: "
                    + "the discs' audio was lost with it, recreate the discs that stay silent.");
            register();
            me = client.me(state.token());
        }
        limits = me.getAsJsonObject("limits");
        connected = true;
        return me;
    }

    private void register() throws ApiError {
        JsonObject registered = client.register();
        state = new ApiState(registered.get("token").getAsString(), apiUrl.get(), "");
        saveState();
        logger.info("Registered this server on the URLCustomDiscs API.");
    }

    /** Submits a job, waits for its end and returns its result. */
    private JsonObject runJob(Desired desired, JsonObject audio, IntConsumer onQueued) throws ApiError {
        if (!connected) {
            connect();
        }
        JsonObject request = new JsonObject();
        JsonArray list = new JsonArray();
        for (Entry entry : desired.entries()) {
            JsonObject disc = new JsonObject();
            disc.addProperty("id", entry.id());
            disc.addProperty("name", entry.name());
            disc.addProperty("slot", entry.slot());
            disc.addProperty("mode", entry.mode().id());
            list.add(disc);
        }
        request.add("discs", list);
        if (audio != null) {
            request.add("audio", audio);
        }
        request.addProperty("bedrock", bedrock);
        if (legacyPack) {
            request.addProperty("legacy", true);
        }

        JsonObject job = submit(request);
        String id = job.get("job").getAsString();
        long deadline = System.currentTimeMillis() + JOB_TIMEOUT_MILLIS;
        int lastPosition = 0;
        while (true) {
            String jobState = job.get("state").getAsString();
            switch (jobState) {
                case "done" -> {
                    JsonObject result = job.getAsJsonObject("result");
                    state = state.withSyncedState(stateHash(desired));
                    saveState();
                    return result;
                }
                case "failed" -> {
                    JsonObject error = job.getAsJsonObject("error");
                    throw new ApiError(error.get("code").getAsString(), error.get("message").getAsString(),
                            error.has("details") && error.get("details").isJsonObject() ? error.getAsJsonObject("details") : null);
                }
                case "queued" -> {
                    int position = job.has("position") ? job.get("position").getAsInt() : 0;
                    if (position > 1 && position != lastPosition) {
                        onQueued.accept(position);
                    }
                    lastPosition = position;
                }
                default -> {
                    // running
                }
            }
            if (System.currentTimeMillis() > deadline) {
                throw new ApiError("TIMEOUT", "The API did not finish in time.", null);
            }
            sleep(POLL_MILLIS);
            job = client.job(state.token(), id);
        }
    }

    /** Submits, waiting a bit when the API asks to (previous job still running, too many requests). */
    private JsonObject submit(JsonObject request) throws ApiError {
        for (int attempt = 1; ; attempt++) {
            try {
                return client.submitJob(state.token(), request);
            } catch (ApiError e) {
                boolean retry = switch (e.code()) {
                    // e.g. the job of a previous start of the server is still running
                    case "JOB_IN_PROGRESS" -> attempt <= 60;
                    case "RATE_LIMITED" -> attempt <= 6;
                    default -> false;
                };
                if (!retry) {
                    if ("INVALID_TOKEN".equals(e.code())) {
                        connected = false;
                        state = ApiState.EMPTY;
                    }
                    throw e;
                }
                sleep("RATE_LIMITED".equals(e.code()) ? 15_000 : 3_000);
            }
        }
    }

    /** Publishes the Java pack and fetches the Bedrock pack described by a job result or by /servers/me. */
    private void applyPacks(JsonObject packs, Desired desired) {
        JsonElement java = packs.get("java");
        if (java != null && java.isJsonObject()) {
            JsonObject pack = java.getAsJsonObject();
            PublishedPack published = new PublishedPack(pack.get("sha1").getAsString(), PackHosting.API, pack.get("url").getAsString());
            mainThread.execute(() -> javaPublisher.accept(published));
        }
        JsonElement bedrockPack = packs.get("bedrock");
        if (bedrockSink != null && bedrockPack != null && bedrockPack.isJsonObject()) {
            int version = bedrockPack.getAsJsonObject().get("version").getAsInt();
            if (version != bedrockSink.currentVersion()) {
                downloadBedrock(bedrockPack.getAsJsonObject().get("url").getAsString(), version,
                        desired == null ? -1 : desired.entries().size());
            }
        }
        JsonElement missing = packs.get("missingAudio");
        if (missing != null && missing.isJsonArray() && !missing.getAsJsonArray().isEmpty()) {
            logger.warn("The API has no audio for these discs, they are left out of the pack: {}. Recreate them.", missing);
        }
    }

    private void downloadBedrock(String url, int version, int discCount) {
        Path file = null;
        try {
            file = Files.createTempFile(tempDir, "bedrock-", ".mcpack");
            client.download(url, file);
            bedrockSink.accept(file, version, discCount);
        } catch (IOException | ApiError e) {
            logger.error("Could not download the Bedrock pack from the API: {}", e.getMessage());
            deleteQuietly(file);
        }
    }

    private void saveState() {
        try {
            state.save(stateFile);
        } catch (IOException e) {
            logger.error("Could not save {}: {}", stateFile, e.getMessage());
        }
    }

    private <T> T onMainThread(Supplier<T> supplier) {
        return CompletableFuture.supplyAsync(supplier, mainThread).join();
    }

    private static void sleep(long millis) throws ApiError {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiError.unreachable("interrupted");
        }
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // temp/ is emptied at startup
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
