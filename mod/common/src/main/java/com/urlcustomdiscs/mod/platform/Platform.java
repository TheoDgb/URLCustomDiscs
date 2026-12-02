package com.urlcustomdiscs.mod.platform;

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
