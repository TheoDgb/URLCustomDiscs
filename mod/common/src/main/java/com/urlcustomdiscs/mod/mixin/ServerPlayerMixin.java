package com.urlcustomdiscs.mod.mixin;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalInt;

/**
 * A container was opened: its disc copies are brought up to date (plugin: InventoryOpenEvent). NeoForge's overload for
 * modded containers is covered by its PlayerContainerEvent.Open (NeoForgeEntrypoint): a second injection here, on a
 * method Fabric does not have, was applied to this one in 1.21.11 and crashed the game.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {

    @Inject(method = "openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;", at = @At("RETURN"))
    private void urlcustomdiscs$refreshOpenedMenu(MenuProvider provider, CallbackInfoReturnable<OptionalInt> cir) {
        if (cir.getReturnValue().isPresent()) {
            UrlCustomDiscsMod.onMenuOpened((ServerPlayer) (Object) this);
        }
    }
}
