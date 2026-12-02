package com.urlcustomdiscs.mod;

import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscChangeListener;
import com.urlcustomdiscs.disc.DiscRepository;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.storage.DiscStore;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.mod.message.ModMessages;
import com.urlcustomdiscs.mod.pack.ModPackDistributor;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.remote.ApiClient;
import com.urlcustomdiscs.remote.ApiDiscCreator;
import com.urlcustomdiscs.remote.ApiSync;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.Executor;

/**
 * Everything the mod runs on, created once when the mod loads. Files live in config/urlcustomdiscs/:
 * config.yml, messages.yml, data/discs.json, data/api.json, import/ (same layout as the plugin's folder).
 * The API connection lives while a server runs: {@link #serverStarted} to {@link #serverStopping}.
 */
public final class ModServices {

    private final Path folder;
    private final Logger logger;
    private volatile ModConfig config;
    private final ModMessages messages = new ModMessages();
    private final ModPermissions permissions;
    private final DiscService discs;
    private final ModPackDistributor packs;
    private final String version;
    private volatile MinecraftServer server;
    private volatile ApiSync api;
    private volatile DiscCreator creator;

    public ModServices(Path folder, String version, Logger logger) throws IOException {
        this.folder = folder;
        this.version = version;
        this.logger = logger;
        this.permissions = new ModPermissions(this::config);
        reloadFiles();
        Files.createDirectories(importFolder());
        Files.createDirectories(tempFolder());
        DiscRepository repository = new DiscRepository(new DiscStore(folder), logger);
        repository.load();
        this.discs = new DiscService(repository, Clock.systemUTC());
        this.packs = new ModPackDistributor(this::config, messages, logger);
        // A rename or a deletion only changes the disc list: the API rebuilds the packs from it (plugin:
        // ApiPackReactions, here reading the connection of the server running at that time).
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

    private void requestSync() {
        ApiSync sync = api;
        if (sync != null) {
            sync.requestSync();
        }
    }

    /** Connects to the API (registering the first time) and publishes the pack. Server thread. */
    public void serverStarted(MinecraftServer server) {
        this.server = server;
        packs.attach(server);
        ApiClient client = new ApiClient(() -> config().apiUrl(), version);
        ApiSync sync = new ApiSync(client, () -> config().apiUrl(), discs, mainThread(),
                folder.resolve("data").resolve("api.json"), tempFolder(), false, null, packs::publish, logger);
        this.api = sync;
        this.creator = new ApiDiscCreator(sync);
        sync.start();
    }

    public void serverStopping() {
        ApiSync sync = api;
        if (sync != null) {
            sync.shutdown();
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

    public ModPackDistributor packs() {
        return packs;
    }

    /** The API connection of the running server, or null before it started. */
    public ApiSync api() {
        return api;
    }

    /** Creates discs through the API, or null before the server started. */
    public DiscCreator creator() {
        return creator;
    }

    /** Re-reads config.yml and messages.yml (/customdisc reload). */
    public void reloadFiles() throws IOException {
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
