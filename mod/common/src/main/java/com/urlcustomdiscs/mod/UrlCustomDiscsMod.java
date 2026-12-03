package com.urlcustomdiscs.mod;

import com.urlcustomdiscs.bedrock.GeyserMapping;
import com.urlcustomdiscs.jukebox.SlotKeys;
import com.urlcustomdiscs.mod.clientmode.ClientModeServer;
import com.urlcustomdiscs.mod.disc.ModSlots;
import com.urlcustomdiscs.mod.network.AudioRequestPayload;
import com.urlcustomdiscs.mod.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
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
            services = new ModServices(folder, platform, "mod-" + platform.loaderName().toLowerCase(java.util.Locale.ROOT) + "/" + platform.modVersion(), LOGGER);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("URLCustomDiscs could not load its files in " + folder, e);
        }
        LOGGER.info("URLCustomDiscs loaded on {}: {} disc(s), mode {}.", platform.loaderName(),
                services.discs().all().size(), services.mode().configName());
        if (platform.geyserLoaded()) {
            installGeyserMapping(platform);
        }
    }

    /**
     * Geyser reads its custom item mappings when it starts: written now, the mapping counts from this startup if
     * Geyser starts after us, otherwise from the next one.
     */
    private static void installGeyserMapping(Platform platform) {
        Path mapping = platform.configDir().resolve(platform.geyserFolderName()).resolve("custom_mappings")
                .resolve(GeyserMapping.FILE_NAME);
        try {
            if (GeyserMapping.writeTo(mapping)) {
                LOGGER.warn("Installed the disc item mapping for Geyser ({}). If Bedrock players see unknown items, "
                        + "restart the server once so Geyser loads it.", mapping);
            }
        } catch (IOException e) {
            LOGGER.error("Could not install the Geyser item mapping: {}", e.getMessage());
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
        ClientModeServer clientMode = services.clientMode();
        if (clientMode != null) {
            clientMode.onJoin(player);
        } else {
            services.packs().send(player);
        }
        services.items().refresh(player);
    }

    /** Client mode: a player asks for disc files (server thread). */
    public static void onAudioRequest(ServerPlayer player, AudioRequestPayload request) {
        ClientModeServer clientMode = services.clientMode();
        if (clientMode != null) {
            clientMode.onRequest(player, request);
        }
    }

    /** End of each server tick. */
    public static void onServerTick(MinecraftServer server) {
        ClientModeServer clientMode = services.clientMode();
        if (clientMode != null) {
            clientMode.tick(server);
        }
    }

    /** A container menu was opened (mixin). */
    public static void onMenuOpened(ServerPlayer player) {
        services.items().refresh(player.level().registryAccess(), player.containerMenu);
    }

    /** A player touches an item on the ground, just before picking it up (mixin). */
    public static void onItemTouched(ServerPlayer player, ItemStack item) {
        services.items().refresh(player.level().registryAccess(), item);
    }

    public static void onPlayerLeave(ServerPlayer player) {
        services.packs().forget(player);
        ClientModeServer clientMode = services.clientMode();
        if (clientMode != null) {
            clientMode.onLeave(player);
        }
    }
}
