package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.command.ModCommands;
import net.neoforged.bus.api.IEventBus;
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
