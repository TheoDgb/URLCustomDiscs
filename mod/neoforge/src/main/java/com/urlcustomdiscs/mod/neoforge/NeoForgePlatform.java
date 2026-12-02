package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.platform.Platform;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class NeoForgePlatform implements Platform {

    @Override
    public String loaderName() {
        return "NeoForge";
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public String modVersion() {
        // Written in the jar's manifest by the build (Implementation-Version); absent in the development run.
        String version = UrlCustomDiscsMod.class.getPackage().getImplementationVersion();
        return version == null ? "dev" : version;
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }
}
