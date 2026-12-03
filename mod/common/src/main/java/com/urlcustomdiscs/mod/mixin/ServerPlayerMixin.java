package com.urlcustomdiscs.mod.mixin;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalInt;
import java.util.function.Consumer;

/** A container was opened: its disc copies are brought up to date (plugin: InventoryOpenEvent). */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {

    @Inject(method = "openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;", at = @At("RETURN"))
    private void urlcustomdiscs$refreshOpenedMenu(MenuProvider provider, CallbackInfoReturnable<OptionalInt> cir) {
        if (cir.getReturnValue().isPresent()) {
            UrlCustomDiscsMod.onMenuOpened((ServerPlayer) (Object) this);
        }
    }

    /** NeoForge only: the overload modded containers use (absent on Fabric, hence require = 0). */
    @Inject(method = "openMenu(Lnet/minecraft/world/MenuProvider;Ljava/util/function/Consumer;)Ljava/util/OptionalInt;",
            at = @At("RETURN"), require = 0)
    private void urlcustomdiscs$refreshOpenedModdedMenu(MenuProvider provider, Consumer<?> extraData,
                                                        CallbackInfoReturnable<OptionalInt> cir) {
        if (cir.getReturnValue().isPresent()) {
            UrlCustomDiscsMod.onMenuOpened((ServerPlayer) (Object) this);
        }
    }
}
