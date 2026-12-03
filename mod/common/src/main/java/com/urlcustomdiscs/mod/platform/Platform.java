package com.urlcustomdiscs.mod.platform;

import com.urlcustomdiscs.mod.network.ModNetwork;
import com.urlcustomdiscs.mod.permission.ModPermissions;

import java.nio.file.Path;
import java.util.ServiceLoader;

/**
 * What the common code needs from the mod loader. Each loader module provides an implementation, listed in its
 * META-INF/services/com.urlcustomdiscs.mod.platform.Platform file.
 */
public interface Platform {

    /** "Fabric" or "NeoForge". */
    String loaderName();

    /** The game's config folder (config/ next to mods/). */
    Path configDir();

    boolean isModLoaded(String modId);

    /** This game is a player's game (singleplayer), not a dedicated server. */
    boolean isPhysicalClient();

    /** Client mode messages to players. */
    ModNetwork network();

    /** How permissions are checked: the loader's permission API, which LuckPerms and others answer. */
    default ModPermissions.PermissionHook permissionHook() {
        return ModPermissions.PermissionHook.OPERATOR_LEVELS;
    }

    /** Geyser's folder in the config folder, where it reads custom_mappings/ ("Geyser-Fabric"...). */
    String geyserFolderName();

    /** Geyser runs on this server: its API classes are there (same check on both loaders). */
    default boolean geyserLoaded() {
        try {
            Class.forName("org.geysermc.geyser.api.GeyserApi", false, Platform.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** Floodgate runs on this server (Geyser itself may be on a proxy). */
    default boolean floodgateLoaded() {
        return isModLoaded("floodgate");
    }

    /** This mod's version, e.g. "1.0.0+26.1.2". */
    String modVersion();

    static Platform get() {
        return Holder.INSTANCE;
    }

    final class Holder {
        private static final Platform INSTANCE = ServiceLoader.load(Platform.class, Platform.class.getClassLoader())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No URLCustomDiscs platform implementation found"));

        private Holder() {
        }
    }
}
