package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** The player's side of client mode (only loaded in a player's game). */
final class NeoForgeClient {

    private NeoForgeClient() {
    }

    static void init(IEventBus modEventBus) {
        ClientDiscs.init(FMLPaths.GAMEDIR.get(), payload -> PacketDistributor.sendToServer(payload));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientDiscs.onDisconnect());
    }

    /*
     * Before NeoForge 21.7 there is no RegisterClientPayloadHandlersEvent: the client handlers are given with the
     * payload types (NeoForgeEntrypoint), and only run in a player's game.
     */
    static void onCatalog(DiscCatalogPayload payload) {
        ClientDiscs.onCatalog(payload);
    }

    static void onChunk(AudioChunkPayload payload) {
        ClientDiscs.onChunk(payload);
    }
}
