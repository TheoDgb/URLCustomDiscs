package com.urlcustomdiscs.mod.mixin.client;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client mode: our slot sounds exist without a resource pack (they play the cached files). */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {

    @Inject(method = "getSoundEvent", at = @At("HEAD"), cancellable = true)
    private void urlcustomdiscs$slotSound(ResourceLocation id, CallbackInfoReturnable<WeighedSoundEvents> cir) {
        WeighedSoundEvents event = ClientDiscs.soundEvent(id);
        if (event != null) {
            cir.setReturnValue(event);
        }
    }
}
