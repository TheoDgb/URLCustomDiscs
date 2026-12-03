package com.urlcustomdiscs.mod.fabric;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.command.ModCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.AudioRequestPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class FabricEntrypoint implements ModInitializer {

    @Override
    public void onInitialize() {
        UrlCustomDiscsMod.init();
        // Client mode messages (registered on both sides: a game with the mod accepts them).
        PayloadTypeRegistry.clientboundPlay().register(DiscCatalogPayload.TYPE, DiscCatalogPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AudioChunkPayload.TYPE, AudioChunkPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AudioRequestPayload.TYPE, AudioRequestPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AudioRequestPayload.TYPE,
                (payload, context) -> UrlCustomDiscsMod.onAudioRequest(context.player(), payload));
        ServerTickEvents.END_SERVER_TICK.register(UrlCustomDiscsMod::onServerTick);
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> ModCommands.register(dispatcher, UrlCustomDiscsMod.services()));
        ServerLifecycleEvents.SERVER_STARTED.register(UrlCustomDiscsMod::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(UrlCustomDiscsMod::onServerStopping);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> UrlCustomDiscsMod.onPlayerJoin(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UrlCustomDiscsMod.onPlayerLeave(handler.player));
    }
}
