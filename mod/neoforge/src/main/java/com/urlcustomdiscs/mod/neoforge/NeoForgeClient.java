package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The player's side of client mode (only loaded in a player's game). */
final class NeoForgeClient {

    private NeoForgeClient() {
    }

    static void init(IEventBus modEventBus) {
        ClientDiscs.init(FMLPaths.GAMEDIR.get(), payload -> ClientPacketDistributor.sendToServer(payload));
        modEventBus.addListener((RegisterClientPayloadHandlersEvent event) -> {
            event.register(DiscCatalogPayload.TYPE, (payload, context) -> ClientDiscs.onCatalog(payload));
            event.register(AudioChunkPayload.TYPE, (payload, context) -> ClientDiscs.onChunk(payload));
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientDiscs.onDisconnect());
    }
}
