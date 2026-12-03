package com.urlcustomdiscs.mod.mixin.client;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client mode: "Now playing" and item names show the disc's name, which the resource pack gives otherwise. */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {

    @Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
    private void urlcustomdiscs$discName(String key, String fallback, CallbackInfoReturnable<String> cir) {
        String name = ClientDiscs.name(key);
        if (name != null) {
            cir.setReturnValue(name);
        }
    }

    @Inject(method = "has", at = @At("HEAD"), cancellable = true)
    private void urlcustomdiscs$hasDiscName(String key, CallbackInfoReturnable<Boolean> cir) {
        if (ClientDiscs.name(key) != null) {
            cir.setReturnValue(true);
        }
    }
}
