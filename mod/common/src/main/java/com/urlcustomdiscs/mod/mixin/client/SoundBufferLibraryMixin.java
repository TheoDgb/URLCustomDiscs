package com.urlcustomdiscs.mod.mixin.client;

import com.urlcustomdiscs.mod.client.ClientDiscs;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;

/** Client mode: our slot sounds are read from the cached file, decoded as they play. */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {

    @Inject(method = "getStream", at = @At("HEAD"), cancellable = true)
    private void urlcustomdiscs$cachedDisc(ResourceLocation path, boolean looping, CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
        if (ClientDiscs.isOurStream(path)) {
            cir.setReturnValue(CompletableFuture.supplyAsync(() -> {
                try {
                    return ClientDiscs.openStream(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, Util.nonCriticalIoPool()));
        }
    }
}
