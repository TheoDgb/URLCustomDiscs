package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.command.ModCommands;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.AudioRequestPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.minecraft.server.level.ServerPlayer;

@Mod(UrlCustomDiscsMod.MOD_ID)
public final class NeoForgeEntrypoint {

    public NeoForgeEntrypoint(IEventBus modEventBus) {
        UrlCustomDiscsMod.init();
        // Client mode messages. Optional: players without the mod can still connect (and are told to install it).
        modEventBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToClient(DiscCatalogPayload.TYPE, DiscCatalogPayload.CODEC)
                .playToClient(AudioChunkPayload.TYPE, AudioChunkPayload.CODEC)
                .playToServer(AudioRequestPayload.TYPE, AudioRequestPayload.CODEC,
                        (payload, context) -> UrlCustomDiscsMod.onAudioRequest((ServerPlayer) context.player(), payload)));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> UrlCustomDiscsMod.onServerTick(event.getServer()));
        if (FMLEnvironment.getDist().isClient()) {
            NeoForgeClient.init(modEventBus);
        }
        NeoForge.EVENT_BUS.addListener(NeoForgePermissions::registerNodes);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> ModCommands.register(event.getDispatcher(), UrlCustomDiscsMod.services()));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> UrlCustomDiscsMod.onServerStarted(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> UrlCustomDiscsMod.onServerStopping(event.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                UrlCustomDiscsMod.onPlayerJoin(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                UrlCustomDiscsMod.onPlayerLeave(player);
            }
        });
    }
}
