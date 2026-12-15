package com.urlcustomdiscs;

import com.urlcustomdiscs.audio.AudioConverter;
import com.urlcustomdiscs.audio.AudioDownloader;
import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.bedrock.BedrockPackBuilder;
import com.urlcustomdiscs.bedrock.BedrockPackService;
import com.urlcustomdiscs.bedrock.GeyserIntegration;
import com.urlcustomdiscs.bedrock.GeyserTranslations;
import com.urlcustomdiscs.bedrock.GeyserMapping;
import com.urlcustomdiscs.command.CommandSupport;
import com.urlcustomdiscs.command.CreateCommand;
import com.urlcustomdiscs.command.CustomDiscCommand;
import com.urlcustomdiscs.command.DebugCommand;
import com.urlcustomdiscs.command.DeleteCommand;
import com.urlcustomdiscs.command.GiveCommand;
import com.urlcustomdiscs.command.InfoCommand;
import com.urlcustomdiscs.command.ListCommand;
import com.urlcustomdiscs.command.PremiumCommand;
import com.urlcustomdiscs.command.ReloadCommand;
import com.urlcustomdiscs.command.SubCommand;
import com.urlcustomdiscs.command.RenameCommand;
import com.urlcustomdiscs.command.ToolsCommand;
import com.urlcustomdiscs.command.VersionCommand;
import com.urlcustomdiscs.config.ConfigService;
import com.urlcustomdiscs.config.HostingMode;
import com.urlcustomdiscs.config.PluginConfig;
import com.urlcustomdiscs.creation.DiscCreationService;
import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.DiscRepository;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.storage.DiscStore;
import com.urlcustomdiscs.item.DiscItemFactory;
import com.urlcustomdiscs.item.DiscItemInspector;
import com.urlcustomdiscs.item.DiscItemRefresher;
import com.urlcustomdiscs.jukebox.JukeboxPlaybacks;
import com.urlcustomdiscs.listener.DiscChangeReactions;
import com.urlcustomdiscs.listener.DiscCopyListener;
import com.urlcustomdiscs.listener.JukeboxListener;
import com.urlcustomdiscs.listener.PlayerJoinListener;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.listener.PackListener;
import com.urlcustomdiscs.pack.JavaPackBuilder;
import com.urlcustomdiscs.pack.PackBuild;
import com.urlcustomdiscs.pack.PackDistributor;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.pack.PackHttpServer;
import com.urlcustomdiscs.pack.PackPublisher;
import com.urlcustomdiscs.pack.PackReactions;
import com.urlcustomdiscs.pack.PackService;
import com.urlcustomdiscs.pack.PackSizeWarning;
import com.urlcustomdiscs.permission.DiscPermissions;
import com.urlcustomdiscs.permission.Permissions;
import com.urlcustomdiscs.remote.ApiBedrockPack;
import com.urlcustomdiscs.remote.ApiClient;
import com.urlcustomdiscs.remote.ApiDiscCreator;
import com.urlcustomdiscs.remote.ApiPackReactions;
import com.urlcustomdiscs.remote.ApiSync;
import com.urlcustomdiscs.task.TaskService;
import com.urlcustomdiscs.tool.Platform;
import com.urlcustomdiscs.tool.Tool;
import com.urlcustomdiscs.tool.ToolManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Chunk;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * Entry point. This class only creates the services and wires them together:
 * no business logic lives here.
 */
public final class URLCustomDiscsPlugin extends JavaPlugin {

    private ConfigService configService;
    private Messages messages;
    private TaskService taskService;
    private DiscService discService;
    private DiscItemFactory discItems;
    private DiscItemInspector discInspector;
    private DiscItemRefresher discRefresher;
    private JukeboxPlaybacks playbacks;
    private DiscPermissions discPermissions;
    private PluginPaths paths;
    private PackService packService;
    private HostingMode mode;
    private DiscCreator discCreator;
    private ApiSync apiSync;
    /** Geyser is here and started: checked once in onEnable, Geyser loads before this plugin. */
    private boolean geyserReady;
    private PackDistributor packDistributor;
    private PackHttpServer packHttpServer;
    private ToolManager toolManager;
    /** Debug: sends the Bedrock reload form to everyone; -1 without Geyser. */
    private IntSupplier bedrockReloadDebug = () -> -1;

    @Override
    public void onEnable() {
        // 1. Core services
        this.configService = new ConfigService(this);
        this.messages = new Messages(this);
        this.taskService = new TaskService(runnable -> {
            if (getServer().isPrimaryThread()) {
                runnable.run();
            } else if (isEnabled()) {
                getServer().getScheduler().runTask(this, runnable);
            }
        });
        configService.load();
        messages.load();

        this.paths = PluginPaths.of(getDataFolder().toPath());
        try {
            paths.createDirectories();
            paths.cleanTemp();
        } catch (IOException e) {
            getSLF4JLogger().error("Could not prepare the plugin folders. Plugin disabled.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 2. Discs. Without them the plugin is useless, and running on an unreadable
        //    discs.json could overwrite it: stop here rather than lose data.
        DiscRepository repository = new DiscRepository(new DiscStore(getDataFolder().toPath()), getSLF4JLogger());
        try {
            repository.load();
        } catch (IOException e) {
            getSLF4JLogger().error("Could not read {}. Fix or remove the file, then restart. Plugin disabled.",
                DiscStore.RELATIVE_PATH, e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        this.discService = new DiscService(repository, Clock.systemUTC());
        this.discItems = new DiscItemFactory(this);
        this.discInspector = new DiscItemInspector(discItems, discService);
        this.discRefresher = new DiscItemRefresher(discItems, discInspector, messages);
        this.discPermissions = new DiscPermissions(configService);

        // 3. Jukeboxes: Minecraft plays the discs, the plugin stops them at their real end.
        this.playbacks = new JukeboxPlaybacks(discItems, discInspector);
        discService.addListener(new DiscChangeReactions(playbacks, discRefresher));
        getServer().getScheduler().runTaskTimer(this, playbacks::tick, 10L, 10L);
        // Chunks loaded before the plugin was enabled (spawn) never fire ChunkLoadEvent for us.
        getServer().getWorlds().forEach(world -> {
            for (Chunk chunk : world.getLoadedChunks()) {
                playbacks.handleLoadedChunk(chunk);
            }
        });

        // 4. Getting the pack to Java players, in both modes.
        this.packDistributor = new PackDistributor(configService, messages, getSLF4JLogger());
        this.geyserReady = checkGeyser();
        if (geyserReady) {
            // Even with bedrock.enabled: off, Bedrock players must not get the Java pack.
            packDistributor.useBedrockCheck(GeyserIntegration.bedrockPlayerCheck());
        }
        playbacks.useBedrockCheck(packDistributor::isBedrock);

        // 5. Creation and packs: on this server, or through the API. Fixed until the next restart.
        this.mode = configService.get().mode();
        if (mode == HostingMode.API) {
            setUpApiMode();
        } else {
            setUpSelfHostedMode();
        }

        // 6. Listeners and commands
        registerListeners();
        registerCommands();

        getSLF4JLogger().info("URLCustomDiscs {} enabled.", getPluginMeta().getVersion());
    }

    private void setUpSelfHostedMode() {
        AudioLibrary library = new AudioLibrary(paths.library());
        this.packService = new PackService(new JavaPackBuilder(library, true), discService,
            paths.javaPack().resolve("URLCustomDiscs.zip"), paths.temp(), getSLF4JLogger());
        discService.addListener(new PackReactions(packService, library));
        // Self-hosted tools: installed or updated in the background, creations wait for them.
        this.toolManager = new ToolManager(Platform.current(), paths.bin(), paths.temp(),
            () -> configService.get().tools(), getSLF4JLogger());
        taskService.runAsync(toolManager::prepare);
        AudioConverter converter = new AudioConverter(() -> new AudioConverter.Tools(
            toolManager.command(Tool.FFMPEG, "ffmpeg").orElse("ffmpeg"),
            toolManager.command(Tool.FFMPEG, "ffprobe").orElse("ffprobe")));
        AudioDownloader downloader = new AudioDownloader(toolManager, paths.temp());
        this.discCreator = new DiscCreationService(downloader, converter, library, discService, packService,
            toolManager, taskService, paths.temp());

        // The hosting method is fixed until the next restart.
        PackHosting hosting = configService.get().resourcePack().hosting();
        packService.addBuildListener(new PackSizeWarning((key, sizeMb, limitMb) -> taskService.runSync(() -> {
            for (Player player : getServer().getOnlinePlayers()) {
                if (player.hasPermission(Permissions.DELETE)) {
                    messages.send(player, key, Placeholder.unparsed("size", String.valueOf(sizeMb)),
                        Placeholder.unparsed("limit", String.valueOf(limitMb)));
                }
            }
        }), getSLF4JLogger()));
        packService.addBuildListener(new PackPublisher(this::publisherSettings, hosting,
            published -> taskService.runSync(() -> packDistributor.publish(published)), getSLF4JLogger()));
        if (hosting == PackHosting.HTTP_SERVER) {
            startHttpServer(paths.javaPack().resolve("URLCustomDiscs.zip"));
        }

        // Bedrock players (Geyser): built after each Java pack, on the same thread.
        setUpBedrock(library);
        packService.requestBuild();
    }

    private PackPublisher.Settings publisherSettings() {
        PluginConfig.ResourcePack settings = configService.get().resourcePack();
        return new PackPublisher.Settings(settings.exportPath(), settings.copyPath(), settings.copyPublicUrl(),
            settings.phpUploadUrl(), settings.phpPublicUrl(), settings.phpToken());
    }

    /** API mode: the API converts and builds both packs; this server only keeps the disc list. */
    private void setUpApiMode() {
        boolean bedrock = bedrockEnabled();
        boolean geyserHere = geyserReady;
        ApiBedrockPack bedrockPack = null;
        if (bedrock) {
            ApiBedrockPack[] holder = new ApiBedrockPack[1];
            Consumer<BedrockPackBuilder.Result> onNewVersion = result -> { };
            if (geyserHere) {
                GeyserIntegration geyser = new GeyserIntegration(this,
                    () -> holder[0].latest(), () -> configService.get().bedrock().reloadPrompt(), messages, getSLF4JLogger());
                onNewVersion = result -> taskService.runSync(() -> geyser.offerReload(result.version(), false));
                addGeyserNames(geyser);
                geyser.register();
                this.bedrockReloadDebug = () -> geyser.offerReload(geyser.currentVersion(), true);
                installGeyserMappingIfMissing();
            } else if (configService.get().bedrock().exportPath().isEmpty()) {
                getSLF4JLogger().warn("Geyser is not on this server: set bedrock.export-path to copy the Bedrock pack to your Geyser.");
            }
            holder[0] = new ApiBedrockPack(configService, paths.bedrockPack(), onNewVersion, getSLF4JLogger());
            bedrockPack = holder[0];
        }

        ApiClient client = new ApiClient(() -> configService.get().apiUrl(), getPluginMeta().getVersion());
        this.apiSync = new ApiSync(client, () -> configService.get().apiUrl(), discService, taskService.mainThread(),
            paths.root().resolve("data").resolve("api.json"), paths.temp(), bedrock, true, bedrockPack,
            packDistributor::publish, getSLF4JLogger());
        discService.addListener(new ApiPackReactions(apiSync));
        this.discCreator = new ApiDiscCreator(apiSync);
        apiSync.start();
    }

    /**
     * Geyser is on this server, started, and its API can be loaded. A Geyser that failed to start
     * (often: not updated yet for a new Minecraft version) must not take this plugin down with it.
     */
    private boolean checkGeyser() {
        Plugin geyser = getServer().getPluginManager().getPlugin("Geyser-Spigot");
        if (geyser == null) {
            return false;
        }
        if (!geyser.isEnabled()) {
            getSLF4JLogger().warn("Geyser is installed but did not start (maybe not updated yet for this Minecraft version). "
                + "Bedrock support stays off until a restart with a working Geyser.");
            return false;
        }
        try {
            Class.forName("org.geysermc.geyser.api.GeyserApi", false, getClass().getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            getSLF4JLogger().warn("Geyser is installed but its API cannot be loaded: Bedrock support is off.", e);
            return false;
        }
    }

    private static boolean isEnabled(Plugin plugin) {
        return plugin != null && plugin.isEnabled();
    }

    /** bedrock.enabled: on, off, or auto (Geyser or Floodgate on this server). */
    private boolean bedrockEnabled() {
        var pluginManager = getServer().getPluginManager();
        return switch (configService.get().bedrock().mode()) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> geyserReady || isEnabled(pluginManager.getPlugin("floodgate"));
        };
    }

    private void setUpBedrock(AudioLibrary library) {
        if (!bedrockEnabled()) {
            return;
        }
        boolean geyserHere = geyserReady;
        PluginConfig.Bedrock settings = configService.get().bedrock();

        if (geyserHere) {
            setUpGeyser(library);
        } else {
            packService.addBuildListener(new BedrockPackService(new BedrockPackBuilder(library), discService,
                () -> configService.get().bedrock().exportPath(), paths.bedrockPack(), paths.temp(), result -> { },
                getSLF4JLogger()));
            if (settings.exportPath().isEmpty()) {
                getSLF4JLogger().warn("Geyser is not on this server: the Bedrock pack is built in {} but nobody uses it. "
                    + "Set bedrock.export-path to copy it to your Geyser.", paths.bedrockPack());
            }
        }
    }

    /** Only called when Geyser is on this server: the Geyser classes are never loaded otherwise. */
    private void setUpGeyser(AudioLibrary library) {
        BedrockPackService[] service = new BedrockPackService[1];
        GeyserIntegration geyser = new GeyserIntegration(this,
            () -> service[0] == null ? Optional.empty() : service[0].latest(),
            () -> configService.get().bedrock().reloadPrompt(), messages, getSLF4JLogger());
        service[0] = new BedrockPackService(new BedrockPackBuilder(library), discService,
            () -> configService.get().bedrock().exportPath(), paths.bedrockPack(), paths.temp(),
            result -> taskService.runSync(() -> geyser.offerReload(result.version(), false)), getSLF4JLogger());
        packService.addBuildListener(service[0]);
        addGeyserNames(geyser);
        geyser.register();
        this.bedrockReloadDebug = () -> geyser.offerReload(geyser.currentVersion(), true);
        installGeyserMappingIfMissing();
    }

    /** Disc names in Bedrock's Now Playing, kept up to date (until now only the names known at startup). */
    private void addGeyserNames(GeyserIntegration geyser) {
        GeyserTranslations names = new GeyserTranslations(discService::all, getSLF4JLogger());
        geyser.setOnSession(names::refresh);
        discService.addListener(names.listener());
    }

    /** Normally done at bootstrap; a Geyser installed during this run only gets it now (restart needed). */
    private void installGeyserMappingIfMissing() {
        Path mapping = getDataFolder().toPath().toAbsolutePath().getParent()
            .resolve("Geyser-Spigot").resolve("custom_mappings").resolve(GeyserMapping.FILE_NAME);
        try {
            if (GeyserMapping.writeTo(mapping)) {
                getSLF4JLogger().warn("Installed the disc item mapping for Geyser. Restart the server once so Geyser loads it.");
            }
        } catch (IOException e) {
            getSLF4JLogger().error("Could not install the Geyser item mapping: {}", e.getMessage());
        }
    }

    private void startHttpServer(Path packFile) {
        int port = configService.get().resourcePack().httpPort();
        this.packHttpServer = new PackHttpServer(() -> packService.latest().map(PackBuild::file).or(() -> Optional.of(packFile)));
        try {
            packHttpServer.start(port);
            getSLF4JLogger().info("Serving the resource pack on port {}.", port);
        } catch (IOException | RuntimeException e) {
            packHttpServer = null;
            getSLF4JLogger().error("Could not start the resource pack HTTP server on port {}: {}. "
                + "Is the port already used? Change resource-pack.http-server.port.", port, e.getMessage());
        }
    }

    @Override
    public void onDisable() {
        if (packHttpServer != null) {
            packHttpServer.stop();
        }
        if (taskService != null) {
            taskService.shutdown();
        }
        if (packService != null) {
            packService.shutdown();
        }
        if (apiSync != null) {
            apiSync.shutdown();
        }
    }

    /** Reloads every file-backed setting. Called by /customdisc reload. */
    public void reload() {
        configService.load();
        messages.load();
    }

    private void registerListeners() {
        var pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(new PlayerJoinListener(configService, getSLF4JLogger()), this);
        pluginManager.registerEvents(new JukeboxListener(this, discInspector, discRefresher, playbacks, messages), this);
        pluginManager.registerEvents(new DiscCopyListener(this, discRefresher), this);
        pluginManager.registerEvents(new PackListener(packDistributor, getSLF4JLogger()), this);
    }

    private void registerCommands() {
        var logger = getSLF4JLogger();
        var support = new CommandSupport(messages, discService);
        List<SubCommand> commands = new ArrayList<>(List.of(
            new CreateCommand(messages, configService, discService, discCreator, discItems, discPermissions,
                support, taskService, paths.importDir(), logger),
            new GiveCommand(messages, discService, discItems, support),
            new ListCommand(messages, discService),
            new InfoCommand(messages, discService, discItems, support),
            new RenameCommand(messages, discService, discPermissions, support, logger),
            new DeleteCommand(messages, discService, discPermissions, support, logger),
            new DebugCommand(messages, discService, discItems, playbacks, discPermissions, support,
                () -> bedrockReloadDebug.getAsInt(), logger),
            new VersionCommand(messages, getPluginMeta().getVersion()),
            new ReloadCommand(messages, this::reload, logger)
        ));
        // The tools only exist in self-hosted mode: the API does the conversion otherwise.
        if (mode == HostingMode.SELF_HOSTED) {
            commands.add(new ToolsCommand(messages, toolManager, taskService));
        } else {
            commands.add(new PremiumCommand(messages, apiSync, taskService));
        }
        var rootCommand = new CustomDiscCommand(messages, commands);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
            event.registrar().register(rootCommand.build(), "Manage custom music discs."));
    }
}
