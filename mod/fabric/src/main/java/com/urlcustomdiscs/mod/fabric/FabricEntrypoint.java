package com.urlcustomdiscs.mod.fabric;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import net.fabricmc.api.ModInitializer;

public final class FabricEntrypoint implements ModInitializer {

    @Override
    public void onInitialize() {
        UrlCustomDiscsMod.init();
    }
}
