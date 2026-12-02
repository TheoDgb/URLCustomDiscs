package com.urlcustomdiscs.mod.mixin;

import com.urlcustomdiscs.mod.jukebox.DiscLengths;
import net.minecraft.core.Holder;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.OptionalLong;

/** Stops our discs at their real length instead of the slot's (see {@link DiscLengths}). */
@Mixin(JukeboxSongPlayer.class)
public abstract class JukeboxSongPlayerMixin {

    @Shadow
    private long ticksSinceSongStarted;

    @Shadow
    private Holder<JukeboxSong> song;

    @Shadow
    public abstract void stop(LevelAccessor level, BlockState blockState);

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void urlcustomdiscs$stopAtRealEnd(LevelAccessor level, BlockState blockState, CallbackInfo ci) {
        OptionalLong length = DiscLengths.lengthInTicks(song);
        if (length.isPresent() && ticksSinceSongStarted >= length.getAsLong()) {
            stop(level, blockState);
            ci.cancel();
        }
    }
}
