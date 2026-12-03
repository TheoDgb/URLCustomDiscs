package com.urlcustomdiscs.mod.mixin;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A disc on the ground is brought up to date before a player picks it up (plugin: EntityPickupItemEvent). */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    @Inject(method = "playerTouch", at = @At("HEAD"))
    private void urlcustomdiscs$refreshPickedUp(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer) {
            UrlCustomDiscsMod.onItemTouched(serverPlayer, ((ItemEntity) (Object) this).getItem());
        }
    }
}
