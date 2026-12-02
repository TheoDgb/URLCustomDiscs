package com.urlcustomdiscs.mod.fabric;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.command.ModCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class FabricEntrypoint implements ModInitializer {

    @Override
    public void onInitialize() {
        UrlCustomDiscsMod.init();
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> ModCommands.register(dispatcher, UrlCustomDiscsMod.services()));
        ServerLifecycleEvents.SERVER_STARTED.register(UrlCustomDiscsMod::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(UrlCustomDiscsMod::onServerStopping);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> UrlCustomDiscsMod.onPlayerJoin(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UrlCustomDiscsMod.onPlayerLeave(handler.player));
    }
}
