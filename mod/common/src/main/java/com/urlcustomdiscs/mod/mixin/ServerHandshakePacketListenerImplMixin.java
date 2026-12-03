package com.urlcustomdiscs.mod.mixin;

import com.urlcustomdiscs.mod.pack.JoinAddresses;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.handshake.ClientIntent;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.server.network.ServerHandshakePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records the address the player typed (self-hosted http-server: the pack URL uses it, so it reaches this
 * machine the same way the game did).
 */
@Mixin(ServerHandshakePacketListenerImpl.class)
public abstract class ServerHandshakePacketListenerImplMixin {

    @Shadow
    @Final
    private Connection connection;

    @Inject(method = "handleIntention", at = @At("HEAD"))
    private void urlcustomdiscs$rememberHost(ClientIntentionPacket packet, CallbackInfo ci) {
        if (packet.intention() != ClientIntent.STATUS) {
            JoinAddresses.remember(connection.getRemoteAddress(), packet.hostName());
        }
    }
}
