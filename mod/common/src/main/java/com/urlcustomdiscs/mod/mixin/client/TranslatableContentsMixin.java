package com.urlcustomdiscs.mod.mixin.client;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client mode: Minecraft keeps each translated text until the language changes. The jukebox songs' descriptions
 * ("Now playing", the grey line under the item) are the same objects for the whole game, so after a rename they
 * would keep the old name: our disc texts are translated again whenever the disc list changes.
 */
@Mixin(TranslatableContents.class)
public abstract class TranslatableContentsMixin {

    @Shadow
    @Final
    private String key;

    @Shadow
    private Language decomposedWith;

    /** {@link ClientDiscs#generation()} when this text was last translated. */
    @Unique
    private int urlcustomdiscs$generation = -1;

    @Inject(method = "decompose", at = @At("HEAD"))
    private void urlcustomdiscs$forgetOldName(CallbackInfo ci) {
        if (key.startsWith(ClientDiscs.TRANSLATION_PREFIX)) {
            int generation = ClientDiscs.generation();
            if (generation != urlcustomdiscs$generation) {
                decomposedWith = null;
                urlcustomdiscs$generation = generation;
            }
        }
    }
}
