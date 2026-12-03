package com.urlcustomdiscs.mod.fabric;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/** The player's side of client mode: receives the disc list and files from the server. */
public final class FabricClientEntrypoint implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientDiscs.init(FabricLoader.getInstance().getGameDir(), ClientPlayNetworking::send);
        ClientPlayNetworking.registerGlobalReceiver(DiscCatalogPayload.TYPE, (payload, context) -> ClientDiscs.onCatalog(payload));
        ClientPlayNetworking.registerGlobalReceiver(AudioChunkPayload.TYPE, (payload, context) -> ClientDiscs.onChunk(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientDiscs.onDisconnect());
    }
}
