package com.urlcustomdiscs.mod;

import com.urlcustomdiscs.audio.AudioConverter;
import com.urlcustomdiscs.audio.AudioDownloader;
import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.bedrock.BedrockPackBuilder;
import com.urlcustomdiscs.bedrock.BedrockPackService;
import com.urlcustomdiscs.bedrock.GeyserTranslations;
import com.urlcustomdiscs.config.HostingMode;
import com.urlcustomdiscs.creation.DiscCreationService;
import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscChangeListener;
import com.urlcustomdiscs.disc.DiscRepository;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.storage.DiscStore;
import com.urlcustomdiscs.mod.bedrock.ModApiBedrockPack;
import com.urlcustomdiscs.mod.bedrock.ModGeyser;
import com.urlcustomdiscs.mod.clientmode.ClientAudioStore;
import com.urlcustomdiscs.mod.clientmode.ClientModeCreator;
import com.urlcustomdiscs.mod.clientmode.ClientModeServer;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.mod.config.YamlUpdater;
import com.urlcustomdiscs.mod.disc.ModItemRefresher;
import com.urlcustomdiscs.mod.message.ModMessages;
import com.urlcustomdiscs.mod.pack.ModPackDistributor;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.mod.platform.Platform;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.pack.JavaPackBuilder;
import com.urlcustomdiscs.pack.PackBuild;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.pack.PackHttpServer;
import com.urlcustomdiscs.pack.PackPublisher;
import com.urlcustomdiscs.pack.PackReactions;
import com.urlcustomdiscs.pack.PackService;
import com.urlcustomdiscs.pack.PackSizeWarning;
import com.urlcustomdiscs.remote.ApiClient;
import com.urlcustomdiscs.remote.ApiDiscCreator;
import com.urlcustomdiscs.remote.ApiSync;
import com.urlcustomdiscs.task.TaskService;
import com.urlcustomdiscs.tool.Tool;
import com.urlcustomdiscs.tool.ToolManager;
import com.urlcustomdiscs.mod.message.text.Placeholder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.stream.Stream;

/**
 * Everything the mod runs on, created once when the mod loads. Files live in config/urlcustomdiscs/:
 * config.yml, messages.yml, data/discs.json, data/api.json, import/, and in self-hosted mode library/,
 * pack/java/, bin/ (same layout as the plugin's folder).
 *
 * <p>The mode is fixed when the mod loads. Nothing runs before a server starts (the mod also loads on
 * clients): the API connection and the pack HTTP server live from {@link #serverStarted} to
 * {@link #serverStopping}; the self-hosted pack and tools are set up at the first server start and kept.
 */
public final class ModServices {

    private final Path folder;
    private final Logger logger;
    private volatile ModConfig config;
    private final ModMessages messages = new ModMessages();
    private final ModPermissions permissions;
    private final DiscService discs;
    private final ModPackDistributor packs;
    private final ModItemRefresher items;
    private final String version;
    private final Platform platform;
    private final HostingMode mode;
    private final TaskService tasks;
    /** Self-hosted mode, set up at the first server start. */
    private SelfHosted selfHosted;
    private PackHttpServer httpServer;
    /** Created once, on the first server start with Geyser here (Geyser events stay subscribed). */
    private ModGeyser geyser;
    private volatile ModApiBedrockPack bedrockPack;
    private volatile MinecraftServer server;
    private volatile ApiSync api;
    private volatile DiscCreator creator;
    /** Client mode, set at the first server start. */
    private volatile ClientAudioStore clientAudio;
    private volatile ClientModeServer clientMode;

    public ModServices(Path folder, Platform platform, String version, Logger logger) throws IOException {
        this.folder = folder;
        this.platform = platform;
        this.version = version;
        this.logger = logger;
        this.permissions = new ModPermissions(this::config, platform.permissionHook());
        reloadFiles();
        HostingMode configured = config.mode();
        if (configured == null) {
            logger.error("Unknown mode \"{}\" in config.yml (api, self-hosted or client): using api.", config.rawMode());
            configured = HostingMode.API;
        }
        if (platform.isPhysicalClient() && configured != HostingMode.CLIENT) {
            // Singleplayer (and LAN): the hidden server runs on this player's game, which has the mod.
            logger.info("Singleplayer: discs use the client mode (no resource pack).");
            configured = HostingMode.CLIENT;
        }
        this.mode = configured;
        this.tasks = new TaskService(mainThread());
        Files.createDirectories(importFolder());
        Files.createDirectories(tempFolder());
        DiscRepository repository = new DiscRepository(new DiscStore(folder), logger);
        repository.load();
        this.discs = new DiscService(repository, Clock.systemUTC());
        this.packs = new ModPackDistributor(this::config, messages, logger);
        this.items = new ModItemRefresher(discs, messages);
        // Copies held by online players follow every change (plugin: DiscChangeReactions). A new disc can
        // reuse the id of a deleted one: its neutralized copies come back to life.
        discs.addListener(new DiscChangeListener() {
            @Override
            public void onDiscCreated(Disc disc) {
                refreshOnlineCopies();
            }

            @Override
            public void onDiscReplaced(Disc disc) {
                refreshOnlineCopies();
            }

            @Override
            public void onDiscRenamed(Disc disc, Disc overwritten) {
                refreshOnlineCopies();
            }

            @Override
            public void onDiscDeleted(Disc disc) {
                refreshOnlineCopies();
            }
        });
        if (mode == HostingMode.API) {
            listenForApiSync();
        } else if (mode == HostingMode.CLIENT) {
            listenForClientMode();
        }
    }

    /** Client mode: renames and deletions change the catalog players get (creations send it themselves). */
    private void listenForClientMode() {
        discs.addListener(new DiscChangeListener() {
            @Override
            public void onDiscRenamed(Disc disc, Disc overwritten) {
                if (overwritten != null && clientAudio != null) {
                    clientAudio.remove(overwritten.id());
                }
                broadcastCatalog();
            }

            @Override
            public void onDiscDeleted(Disc disc) {
                if (clientAudio != null) {
                    clientAudio.remove(disc.id());
                }
                broadcastCatalog();
            }
        });
    }

    private void broadcastCatalog() {
        mainThread().execute(() -> {
            MinecraftServer current = server;
            ClientModeServer clientServer = clientMode;
            if (current != null && clientServer != null) {
                clientServer.broadcastCatalog(current);
            }
        });
    }

    /**
     * A rename or a deletion only changes the disc list: the API rebuilds the packs from it (plugin:
     * ApiPackReactions, here reading the connection of the server running at that time).
     */
    private void listenForApiSync() {
        discs.addListener(new DiscChangeListener() {
            @Override
            public void onDiscRenamed(Disc disc, Disc overwritten) {
                requestSync();
            }

            @Override
            public void onDiscDeleted(Disc disc) {
                requestSync();
            }
        });
    }

    private void refreshOnlineCopies() {
        mainThread().execute(() -> {
            MinecraftServer current = server;
            if (current != null) {
                items.refreshOnlinePlayers(current);
            }
        });
    }

    private void requestSync() {
        ApiSync sync = api;
        if (sync != null) {
            sync.requestSync();
        }
    }

    /** Server thread. */
    public void serverStarted(MinecraftServer server) {
        this.server = server;
        packs.attach(server);
        switch (mode) {
            case SELF_HOSTED -> startSelfHosted();
            case CLIENT -> startClientMode();
            case API -> startApi();
        }
    }

    /** Client mode: set up once (the files stay the same from one server start to the next). */
    private void startClientMode() {
        if (clientMode != null) {
            return;
        }
        ClientAudioStore store = new ClientAudioStore(folder.resolve("client-audio"),
            folder.resolve("data").resolve("client-audio.json"), logger);
        try {
            cleanTemp();
            store.load();
        } catch (IOException e) {
            logger.error("Client mode: could not read the disc files: {}. Discs cannot be created.", e.getMessage());
            return;
        }
        for (Disc disc : discs.all()) {
            if (store.get(disc.id()).isEmpty()) {
                logger.warn("Client mode: disc {} has no audio file (created in another mode?): recreate it.",
                    disc.displayName());
            }
        }
        store.deleteUnused();
        this.clientAudio = store;
        this.clientMode = new ClientModeServer(discs, store, platform.network(), this::config, messages, logger);
        this.creator = new ClientModeCreator(new AudioDownloader(null, tempFolder()), store, discs, tasks,
            () -> config().clientMaxFileSizeMb(), this::broadcastCatalog);
    }

    /** Connects to the API (registering the first time) and publishes the pack. */
    private void startApi() {
        boolean bedrock = bedrockEnabled();
        if (bedrock) {
            setUpBedrock();
        }
        ApiClient client = new ApiClient(() -> config().apiUrl(), version);
        ApiSync sync = new ApiSync(client, () -> config().apiUrl(), discs, mainThread(),
            folder.resolve("data").resolve("api.json"), tempFolder(), bedrock, true, bedrock ? bedrockPack : null,
            packs::publish, logger);
        this.api = sync;
        this.creator = new ApiDiscCreator(sync);
        sync.start();
    }

    /** bedrock.enabled: on, off, or auto (Geyser or Floodgate on this server). */
    private boolean bedrockEnabled() {
        return switch (config().bedrockMode()) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> platform.geyserLoaded() || platform.floodgateLoaded();
        };
    }

    /** Bedrock pack from the API; with Geyser on this server, given to Bedrock players and announced to them. */
    private void setUpBedrock() {
        if (bedrockPack != null) {
            return;
        }
        setUpGeyser(() -> bedrockPack == null ? null : bedrockPack.latest());
        this.bedrockPack = new ModApiBedrockPack(this::config, folder.resolve("pack").resolve("bedrock"),
            this::offerBedrockReload, logger);
    }

    /**
     * With Geyser on this server: gives it the pack and the Bedrock player check. Otherwise the pack is only
     * useful copied to a Geyser elsewhere (bedrock.export-path).
     */
    private void setUpGeyser(java.util.function.Supplier<ModApiBedrockPack.Latest> latest) {
        if (platform.geyserLoaded()) {
            ModGeyser created = new ModGeyser(latest, () -> config().bedrockReloadPrompt(), messages, logger);
            try {
                created.register();
            } catch (RuntimeException | LinkageError e) {
                // Geyser is installed but did not start (often: not updated yet for this Minecraft version).
                logger.warn("Geyser is installed but did not start (maybe not updated yet for this Minecraft version). "
                    + "Bedrock support stays off until a restart with a working Geyser.", e);
                return;
            }
            // Disc names in Bedrock's Now Playing (Geyser shows "Custom disc" otherwise).
            GeyserTranslations names = new GeyserTranslations(discs::all, logger);
            created.setOnSession(names::refresh);
            discs.addListener(names.listener());
            this.geyser = created;
            packs.useBedrockCheck(ModGeyser::isBedrockPlayer);
        } else if (config().bedrockExportPath().isEmpty()) {
            logger.warn("Geyser is not on this server: set bedrock.export-path to copy the Bedrock pack to your Geyser.");
        }
    }

    /** Offers the Bedrock players with an older pack to reconnect (any thread). */
    private void offerBedrockReload(int version) {
        ModGeyser current = geyser;
        if (current != null) {
            mainThread().execute(() -> current.offerReload(version));
        }
    }

    /** The self-hosted services, once for the whole game; the HTTP server for each server start. */
    private record SelfHosted(PackService packs, ToolManager tools, PackHosting hosting, Path javaPack) {
    }

    private void startSelfHosted() {
        if (selfHosted == null) {
            try {
                selfHosted = setUpSelfHosted();
            } catch (IOException e) {
                logger.error("Could not prepare the self-hosted folders in {}: discs cannot be created.", folder, e);
                return;
            }
        }
        if (selfHosted.hosting() == PackHosting.HTTP_SERVER) {
            startHttpServer();
        }
        // Publishes the pack again for this server (and builds it the first time).
        selfHosted.packs().requestBuild();
    }

    /** Same wiring as the plugin's self-hosted mode. */
    private SelfHosted setUpSelfHosted() throws IOException {
        Path library = folder.resolve("library");
        Path javaPack = folder.resolve("pack").resolve("java").resolve("URLCustomDiscs.zip");
        Path bin = folder.resolve("bin");
        for (Path dir : new Path[]{library, javaPack.getParent(), bin, tempFolder()}) {
            Files.createDirectories(dir);
        }
        cleanTemp();

        AudioLibrary audio = new AudioLibrary(library);
        PackService packService = new PackService(new JavaPackBuilder(audio, true), discs, javaPack, tempFolder(), logger);
        discs.addListener(new PackReactions(packService, audio));
        // Installed or updated in the background; creations wait for them.
        ToolManager tools = new ToolManager(com.urlcustomdiscs.tool.Platform.current(), bin, tempFolder(),
            () -> config().tools(), logger);
        tasks.runAsync(tools::prepare);
        AudioConverter converter = new AudioConverter(() -> new AudioConverter.Tools(
            tools.command(Tool.FFMPEG, "ffmpeg").orElse("ffmpeg"),
            tools.command(Tool.FFMPEG, "ffprobe").orElse("ffprobe")));
        AudioDownloader downloader = new AudioDownloader(tools, tempFolder());
        this.creator = new DiscCreationService(downloader, converter, audio, discs, packService, tools, tasks, tempFolder());

        PackHosting hosting = config().hosting();
        if (hosting == null) {
            logger.error("Unknown resource-pack.hosting \"{}\" in config.yml: using http-server.", config().rawHosting());
            hosting = PackHosting.HTTP_SERVER;
        }
        packService.addBuildListener(new PackSizeWarning(this::warnAdmins, logger));
        packService.addBuildListener(new PackPublisher(() -> config().publisher(), hosting,
            published -> mainThread().execute(() -> packs.publish(published)), logger));

        if (bedrockEnabled()) {
            // Built right after each Java pack, on the same thread.
            BedrockPackService[] bedrock = new BedrockPackService[1];
            setUpGeyser(() -> bedrock[0] == null ? null : bedrock[0].latest()
                .map(result -> new ModApiBedrockPack.Latest(result.file(), result.version())).orElse(null));
            bedrock[0] = new BedrockPackService(new BedrockPackBuilder(audio), discs, () -> config().bedrockExportPath(),
                folder.resolve("pack").resolve("bedrock"), tempFolder(),
                result -> offerBedrockReload(result.version()), logger);
            packService.addBuildListener(bedrock[0]);
        }
        return new SelfHosted(packService, tools, hosting, javaPack);
    }

    private void startHttpServer() {
        int port = config().httpPort();
        PackService packService = selfHosted.packs();
        Path packFile = selfHosted.javaPack();
        PackHttpServer http = new PackHttpServer(() -> packService.latest().map(PackBuild::file).or(() -> Optional.of(packFile)));
        try {
            http.start(port);
            this.httpServer = http;
            logger.info("Serving the resource pack on port {}.", port);
        } catch (IOException | RuntimeException | LinkageError e) {
            logger.error("Could not start the resource pack HTTP server on port {}: {}. "
                + "Is the port already used? Change resource-pack.http-server.port.", port, e.toString());
        }
    }

    /** Pack close to the size Java clients accept: tells the online players who may delete discs. */
    private void warnAdmins(MessageKey key, long sizeMb, long limitMb) {
        mainThread().execute(() -> {
            MinecraftServer current = server;
            if (current == null) {
                return;
            }
            for (ServerPlayer player : current.getPlayerList().getPlayers()) {
                if (permissions.has(player.createCommandSourceStack(), ModPermissions.Action.DELETE)) {
                    messages.send(player, key, Placeholder.unparsed("size", String.valueOf(sizeMb)),
                        Placeholder.unparsed("limit", String.valueOf(limitMb)));
                }
            }
        });
    }

    /** Deletes whatever a crash or a stop left in temp/. */
    private void cleanTemp() throws IOException {
        Path temp = tempFolder();
        try (Stream<Path> files = Files.walk(temp)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                if (!path.equals(temp)) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    public void serverStopping() {
        PackHttpServer http = httpServer;
        if (http != null) {
            http.stop();
            httpServer = null;
        }
        ApiSync sync = api;
        if (sync != null) {
            sync.shutdown();
            api = null;
        }
        packs.detach();
        this.server = null;
    }

    /** Runs on the server thread; right away if no server runs (nothing else could be waiting for it). */
    public Executor mainThread() {
        return runnable -> {
            MinecraftServer current = server;
            if (current != null) {
                current.execute(runnable);
            } else {
                runnable.run();
            }
        };
    }

    public Path importFolder() {
        return folder.resolve("import");
    }

    public Path tempFolder() {
        return folder.resolve("temp");
    }

    public ModItemRefresher items() {
        return items;
    }

    public ModPackDistributor packs() {
        return packs;
    }

    /** The API connection of the running server, or null before it started. */
    public ApiSync api() {
        return api;
    }

    /** api, self-hosted or client, fixed when the mod loads (always client in singleplayer). */
    public HostingMode mode() {
        return mode;
    }

    /** Client mode: the transfers to players, or null (other modes, before the server started). */
    public ClientModeServer clientMode() {
        return clientMode;
    }

    public TaskService tasks() {
        return tasks;
    }

    /** Self-hosted mode: the tools, or null before the first server start (and in API mode). */
    public ToolManager tools() {
        SelfHosted current = selfHosted;
        return current == null ? null : current.tools();
    }

    /** Self-hosted mode: how the pack reaches players, or null before the first server start. */
    public PackHosting hosting() {
        SelfHosted current = selfHosted;
        return current == null ? null : current.hosting();
    }

    /** Creates discs (through the API, or on this server), or null before the server started. */
    public DiscCreator creator() {
        return creator;
    }

    /** Re-reads config.yml and messages.yml (/customdisc reload). */
    public void reloadFiles() throws IOException {
        YamlUpdater.updateAndLog(folder.resolve(ModConfig.FILE_NAME), ModConfig.FILE_NAME, logger);
        YamlUpdater.updateAndLog(folder.resolve(ModMessages.FILE_NAME), ModMessages.FILE_NAME, logger);
        this.config = ModConfig.load(folder.resolve(ModConfig.FILE_NAME));
        messages.load(folder.resolve(ModMessages.FILE_NAME));
    }

    public Path folder() {
        return folder;
    }

    public Logger logger() {
        return logger;
    }

    public ModConfig config() {
        return config;
    }

    public ModMessages messages() {
        return messages;
    }

    public ModPermissions permissions() {
        return permissions;
    }

    public DiscService discs() {
        return discs;
    }
}
