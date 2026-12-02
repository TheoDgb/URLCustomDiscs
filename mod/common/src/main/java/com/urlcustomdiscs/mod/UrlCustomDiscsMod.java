package com.urlcustomdiscs.mod;

import com.urlcustomdiscs.jukebox.SlotKeys;
import com.urlcustomdiscs.mod.platform.Platform;
import com.urlcustomdiscs.pack.PackAssets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entry point of the mod, called by the Fabric and NeoForge entry points.
 *
 * <p>Step 1 (build skeleton): only checks that the shared code is in the jar: the core module (pack assets,
 * slot keys) and the XZ library that core needs at runtime.
 */
public final class UrlCustomDiscsMod {

    public static final String MOD_ID = SlotKeys.NAMESPACE;
    public static final Logger LOGGER = LoggerFactory.getLogger("URLCustomDiscs");

    private UrlCustomDiscsMod() {
    }

    public static void init() {
        Platform platform = Platform.get();
        LOGGER.info("URLCustomDiscs loading on {} (config folder: {}).", platform.loaderName(), platform.configDir());
        LOGGER.info("Core check: {} disc slots, pack icon {} bytes, XZ {}.",
                SlotKeys.SLOT_COUNT, PackAssets.packIcon().length, xzAvailable() ? "available" : "MISSING");
    }

    private static boolean xzAvailable() {
        try {
            Class.forName("org.tukaani.xz.XZInputStream", false, UrlCustomDiscsMod.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
