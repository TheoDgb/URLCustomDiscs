package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(UrlCustomDiscsMod.MOD_ID)
public final class NeoForgeEntrypoint {

    public NeoForgeEntrypoint(IEventBus modEventBus) {
        UrlCustomDiscsMod.init();
    }
}
