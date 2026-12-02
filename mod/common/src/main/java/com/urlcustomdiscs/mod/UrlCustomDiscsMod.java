package com.urlcustomdiscs.mod;

import com.urlcustomdiscs.jukebox.SlotKeys;
import com.urlcustomdiscs.mod.disc.ModSlots;
import com.urlcustomdiscs.mod.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import org.slf4j.LoggerFactory;

/** Common entry point of the mod, called by the Fabric and NeoForge entry points. */
public final class UrlCustomDiscsMod {

    public static final String MOD_ID = SlotKeys.NAMESPACE;
    public static final Logger LOGGER = LoggerFactory.getLogger("URLCustomDiscs");

    private static ModServices services;

    private UrlCustomDiscsMod() {
    }

    public static void init() {
        Platform platform = Platform.get();
        Path folder = platform.configDir().resolve(MOD_ID);
        try {
            services = new ModServices(folder, "mod-" + platform.loaderName().toLowerCase(java.util.Locale.ROOT) + "/" + platform.modVersion(), LOGGER);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("URLCustomDiscs could not load its files in " + folder, e);
        }
        LOGGER.info("URLCustomDiscs loaded on {}: {} disc(s), mode {}.", platform.loaderName(),
                services.discs().all().size(), services.config().mode());
        if (!"api".equals(services.config().mode())) {
            LOGGER.warn("Only mode: api is available in the mod for now, using it.");
        }
    }

    /** Set by {@link #init()}, before any server starts. */
    public static ModServices services() {
        return services;
    }

    /** Server fully started: registries are loaded. */
    public static void onServerStarted(MinecraftServer server) {
        var songs = server.registryAccess().lookupOrThrow(Registries.JUKEBOX_SONG);
        int found = 0;
        for (int slot = 0; slot < SlotKeys.SLOT_COUNT; slot++) {
            if (songs.get(ModSlots.songKey(slot)).isPresent()) {
                found++;
            }
        }
        if (found == SlotKeys.SLOT_COUNT) {
            LOGGER.info("{} jukebox song slots loaded.", found);
        } else {
            LOGGER.error("Only {} of {} jukebox song slots loaded: custom discs will not play.", found, SlotKeys.SLOT_COUNT);
        }
        services.serverStarted(server);
    }

    public static void onServerStopping(MinecraftServer server) {
        services.serverStopping();
    }

    public static void onPlayerJoin(ServerPlayer player) {
        services.packs().send(player);
    }

    public static void onPlayerLeave(ServerPlayer player) {
        services.packs().forget(player);
    }
}
