package com.urlcustomdiscs.api.job;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.api.config.ApiConfig;
import com.urlcustomdiscs.api.db.ServerRecord;
import com.urlcustomdiscs.api.db.ServerRepository;
import com.urlcustomdiscs.api.download.SafeDownloader;
import com.urlcustomdiscs.api.http.ApiException;
import com.urlcustomdiscs.api.storage.PackStorage;
import com.urlcustomdiscs.audio.AudioConversionException;
import com.urlcustomdiscs.audio.AudioConverter;
import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.audio.ConvertedAudio;
import com.urlcustomdiscs.bedrock.BedrockPackBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.pack.JavaPackBuilder;
import com.urlcustomdiscs.pack.PackBuild;
import com.urlcustomdiscs.tool.ToolManager;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Processes a job: gets the new audio (upload or link), converts it, takes the other discs' audio back
 * from the server's current Java pack, rebuilds the packs from scratch with the same builders as
 * self-hosted mode, checks the limits, uploads what changed and deletes what it replaced.
 */
public final class PackJob implements JobQueue.Processor {

    /** ffmpeg rounds durations: a 300.2 s file is still a 5 min file. */
    private static final double DURATION_TOLERANCE_SECONDS = 0.5;

    private final Supplier<ApiConfig> config;
    private final ServerRepository servers;
    private final PackStorage storage;
    private final ToolManager tools;
    private final AudioConverter converter;
    private final SafeDownloader downloader;
    private final Path workRoot;
    private final Logger logger;

    public PackJob(Supplier<ApiConfig> config, ServerRepository servers, PackStorage storage, ToolManager tools,
                   AudioConverter converter, SafeDownloader downloader, Path workRoot, Logger logger) {
        this.config = config;
        this.servers = servers;
        this.storage = storage;
        this.tools = tools;
        this.converter = converter;
        this.downloader = downloader;
        this.workRoot = workRoot;
        this.logger = logger;
    }

    @Override
    public JsonObject process(Job job) throws ApiException {
        ServerRecord server = database(() -> servers.findById(job.serverId()))
                .orElseThrow(() -> new ApiException(404, "UNKNOWN_SERVER", "This server is no longer registered."));
        ApiConfig.Plan plan = config.get().plan(server.effectivePlan(Instant.now()));
        JobRequest request = job.request();
        // A server above its limit (e.g. its membership ended) keeps its discs and can still rename or delete:
        // only adding audio or discs is refused.
        boolean grows = request.audio().isPresent() || request.discs().size() > server.discCount();
        if (request.discs().size() > plan.maxDiscs() && grows) {
            throw new ApiException(403, "DISC_LIMIT", "Your plan allows " + plan.maxDiscs() + " discs.",
                    Map.of("maxDiscs", plan.maxDiscs()));
        }

        Path work = null;
        try {
            work = Files.createTempDirectory(workRoot, "job-");
            AudioLibrary library = new AudioLibrary(work.resolve("audio"));

            JsonObject audioResult = null;
            if (request.audio().isPresent()) {
                JobRequest.Audio audio = request.audio().get();
                double duration = addNewAudio(job, audio, plan, library, work);
                audioResult = new JsonObject();
                audioResult.addProperty("disc", audio.discId());
                audioResult.addProperty("durationSeconds", duration);
            }
            reusePreviousAudio(server, request, library, work, plan);

            List<Disc> discs = toDiscs(request);
            PackBuild javaBuild = new JavaPackBuilder(library, request.legacy()).build(discs, work.resolve("java.zip"), work);
            long javaSize = checkSize(javaBuild.file(), plan, "java", server.javaPack());

            BedrockPackBuilder.Result bedrockBuild = null;
            long bedrockSize = 0;
            if (request.bedrock()) {
                bedrockBuild = new BedrockPackBuilder(library).build(discs, work.resolve("bedrock.mcpack"), work,
                        // The public id is unique to this registration: its pack never collides with
                        // another server's in a Bedrock client's cache.
                        new BedrockPackBuilder.PreviousBuild(server.publicId(), server.bedrockHash(), server.bedrockVersion()));
                bedrockSize = checkSize(bedrockBuild.file(), plan, "bedrock", server.bedrockPack());
            }
            checkQuota(server, javaSize + bedrockSize);

            ServerRecord.StoredPack javaPack = publishJava(server, javaBuild, javaSize);
            ServerRecord.StoredPack bedrockPack = bedrockBuild == null ? null : publishBedrock(server, bedrockBuild, bedrockSize);
            String bedrockHash = bedrockBuild == null ? server.bedrockHash() : bedrockBuild.contentHash();
            int bedrockVersion = bedrockBuild == null ? server.bedrockVersion() : bedrockBuild.version();
            database(() -> {
                servers.updatePacks(server.id(), javaPack, bedrockPack, bedrockHash, bedrockVersion, javaBuild.discCount());
                return null;
            });
            deleteReplaced(server.javaPack(), javaPack);
            deleteReplaced(server.bedrockPack(), bedrockPack);

            JsonObject result = new JsonObject();
            result.add("java", PackJson.java(javaPack, storage));
            result.add("bedrock", PackJson.bedrock(bedrockPack, storage));
            result.add("audio", audioResult);
            JsonArray missing = new JsonArray();
            javaBuild.missingAudio().forEach(missing::add);
            result.add("missingAudio", missing);
            return result;
        } catch (IOException e) {
            logger.error("Job {} failed on a file or storage operation.", job.id(), e);
            throw new ApiException(503, "STORAGE_ERROR", "Could not read or write the packs, try again later.");
        } finally {
            deleteRecursively(work);
        }
    }

    /** Gets, converts and checks the new audio, then puts it in the library. Returns its duration. */
    private double addNewAudio(Job job, JobRequest.Audio audio, ApiConfig.Plan plan, AudioLibrary library, Path work)
            throws ApiException, IOException {
        Path source;
        if (audio.url() != null) {
            source = work.resolve("source");
            downloader.download(audio.url(), source, plan.maxAudioBytes());
        } else {
            source = job.uploadedAudio();
        }
        ConvertedAudio converted;
        try {
            converted = tools.use(() -> converter.convert(source, audio.mode(), work, plan.maxDurationSeconds()));
        } catch (AudioConversionException e) {
            throw switch (e.reason()) {
                case TOOL_NOT_FOUND -> {
                    logger.error("FFmpeg is not available: {}", e.getMessage());
                    yield new ApiException(503, "CONVERTER_UNAVAILABLE", "Audio conversion is unavailable, try again later.");
                }
                case TIMEOUT -> new ApiException(422, "UNSUPPORTED_AUDIO", "The audio took too long to convert.");
                case FAILED -> new ApiException(422, "UNSUPPORTED_AUDIO", "This file could not be read as audio.");
            };
        }
        if (converted.durationSeconds() > plan.maxDurationSeconds() + DURATION_TOLERANCE_SECONDS) {
            throw new ApiException(413, "AUDIO_TOO_LONG", "The audio is longer than " + plan.maxDurationSeconds() + " seconds.",
                    Map.of("maxDurationSeconds", plan.maxDurationSeconds()));
        }
        library.store(audio.discId(), converted.file());
        return converted.durationSeconds();
    }

    /** Copies from the current Java pack the audio of every listed disc that has no new audio. */
    private void reusePreviousAudio(ServerRecord server, JobRequest request, AudioLibrary library, Path work,
                                    ApiConfig.Plan plan) throws IOException {
        Set<String> needed = new HashSet<>();
        for (JobRequest.DiscEntry disc : request.discs()) {
            if (!library.contains(disc.id())) {
                needed.add(disc.id());
            }
        }
        if (needed.isEmpty() || server.javaPack() == null) {
            return;
        }
        Path previous = work.resolve("previous.zip");
        if (!storage.download(server.javaPack().key(), previous)) {
            logger.warn("The current pack of server {} is missing from storage ({}).", server.id(), server.javaPack().key());
            return;
        }
        // A pack is at most maxPackBytes: anything bigger once unzipped was not made by us.
        long budget = plan.maxPackBytes() * 2;
        try (ZipFile zip = new ZipFile(previous.toFile())) {
            for (String id : needed) {
                ZipEntry entry = zip.getEntry(JavaPackBuilder.audioEntry(id));
                if (entry == null) {
                    continue;
                }
                Path extracted = work.resolve("previous-" + id + ".ogg");
                try (InputStream in = zip.getInputStream(entry); OutputStream out = Files.newOutputStream(extracted)) {
                    budget -= copyLimited(in, out, budget);
                }
                library.store(id, extracted);
            }
        }
    }

    private static long copyLimited(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new IOException("The previous pack unzips to more than expected.");
            }
            out.write(buffer, 0, read);
        }
        return total;
    }

    /** The builders only read the id, the name, the slot and (Bedrock) the mode. */
    private static List<Disc> toDiscs(JobRequest request) {
        List<Disc> discs = new ArrayList<>();
        for (JobRequest.DiscEntry entry : request.discs()) {
            discs.add(new Disc(entry.id(), entry.name(), entry.mode(), entry.slot(), 0, null,
                    DiscStatus.READY, Instant.EPOCH, Instant.EPOCH));
        }
        return discs;
    }

    /** Refuses a pack above the plan's limit, unless it is not bigger than the current one (a deletion). */
    private static long checkSize(Path pack, ApiConfig.Plan plan, String kind, ServerRecord.StoredPack current)
            throws IOException, ApiException {
        long size = Files.size(pack);
        if (size > plan.maxPackBytes() && (current == null || size > current.size())) {
            throw new ApiException(413, "PACK_TOO_LARGE", "The " + kind + " pack would be larger than "
                    + plan.maxPackMegabytes() + " MB.", Map.of("pack", kind, "maxPackMegabytes", plan.maxPackMegabytes()));
        }
        return size;
    }

    /** Refuses a job that makes the server use more space when the total is above the quota. */
    private void checkQuota(ServerRecord server, long newBytes) throws ApiException {
        if (newBytes <= server.storedBytes()) {
            return;
        }
        long total = database(servers::totalStoredBytes) - server.storedBytes() + newBytes;
        if (total > config.get().storageQuotaBytes()) {
            logger.warn("Storage quota reached: {} MB used.", total / (1024 * 1024));
            throw new ApiException(503, "STORAGE_FULL", "The API storage is full, try again later.");
        }
    }

    private ServerRecord.StoredPack publishJava(ServerRecord server, PackBuild build, long size) throws IOException {
        ServerRecord.StoredPack current = server.javaPack();
        if (current != null && current.fingerprint().equals(build.sha1())) {
            return current;
        }
        String key = keyPrefix(server) + "java-" + build.sha1() + ".zip";
        storage.upload(key, build.file(), "application/zip");
        return new ServerRecord.StoredPack(key, build.sha1(), size);
    }

    private ServerRecord.StoredPack publishBedrock(ServerRecord server, BedrockPackBuilder.Result build, long size) throws IOException {
        ServerRecord.StoredPack current = server.bedrockPack();
        if (current != null && !build.changed()) {
            return current;
        }
        String key = keyPrefix(server) + "bedrock-" + build.version() + "-" + build.contentHash().substring(0, 12) + ".mcpack";
        storage.upload(key, build.file(), "application/octet-stream");
        return new ServerRecord.StoredPack(key, String.valueOf(build.version()), size);
    }

    /** Only [a-z0-9/._-]: the public id is hex, the rest is ours. */
    private String keyPrefix(ServerRecord server) {
        return config.get().storage().prefix() + server.publicId() + "/";
    }

    private void deleteReplaced(ServerRecord.StoredPack before, ServerRecord.StoredPack after) {
        if (before == null || (after != null && before.key().equals(after.key()))) {
            return;
        }
        try {
            storage.delete(before.key());
        } catch (IOException e) {
            logger.warn("Could not delete the old pack {}: {}", before.key(), e.getMessage());
        }
    }

    private <T> T database(SqlCall<T> call) throws ApiException {
        try {
            return call.run();
        } catch (SQLException e) {
            logger.error("Database error.", e);
            throw ApiException.internal();
        }
    }

    @FunctionalInterface
    private interface SqlCall<T> {
        T run() throws SQLException;
    }

    public static void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // the work folder is emptied at startup
                }
            });
        } catch (IOException ignored) {
            // same
        }
    }
}
