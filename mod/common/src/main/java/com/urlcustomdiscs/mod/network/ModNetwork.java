package com.urlcustomdiscs.mod.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Client mode messages, through each loader's networking API (server side). */
public interface ModNetwork {

    void send(ServerPlayer player, CustomPacketPayload payload);

    /** The player's game has the mod (it accepts our messages). Known once the player joined. */
    boolean hasMod(ServerPlayer player);
}
