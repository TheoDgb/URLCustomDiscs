package com.urlcustomdiscs.mod.jukebox;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.jukebox.SlotKeys;
import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.ModServices;
import net.minecraft.core.Holder;
import net.minecraft.world.item.JukeboxSong;

import java.util.OptionalLong;

/**
 * The real length of our discs. The 512 slot songs are fixed data with a very long length (their disc is not
 * known in advance): Minecraft would play a custom disc "forever". The jukebox asks here instead, through
 * {@link com.urlcustomdiscs.mod.mixin.JukeboxSongPlayerMixin}, and stops the disc at its real end like a
 * vanilla one: comparator signal drops, hoppers can take the disc out, a playlist moves to the next disc.
 */
public final class DiscLengths {

    /** Same margin as vanilla songs, so the very end of the audio is never cut. */
    private static final long END_PADDING_TICKS = 20;

    private DiscLengths() {
    }

    /** Ticks after which this song is over, or empty if it is not one of ours (or its disc is unknown). */
    public static OptionalLong lengthInTicks(Holder<JukeboxSong> song) {
        if (song == null) {
            return OptionalLong.empty();
        }
        var key = song.unwrapKey();
        if (key.isEmpty() || !SlotKeys.NAMESPACE.equals(key.get().identifier().getNamespace())) {
            return OptionalLong.empty();
        }
        int slot = slot(key.get().identifier().getPath());
        ModServices services = UrlCustomDiscsMod.services();
        if (slot < 0 || services == null) {
            return OptionalLong.empty();
        }
        for (Disc disc : services.discs().all()) {
            if (disc.slot() == slot) {
                double seconds = disc.durationSeconds();
                // Unknown duration (0): let the slot's own length apply.
                return seconds > 0 ? OptionalLong.of((long) Math.ceil(seconds * 20) + END_PADDING_TICKS) : OptionalLong.empty();
            }
        }
        // Deleted disc still in a jukebox: nothing to play, stop it right away.
        return OptionalLong.of(0);
    }

    /** "slot_42" → 42, anything else → -1. */
    private static int slot(String path) {
        String prefix = SlotKeys.path(0).replace("0", "");
        if (!path.startsWith(prefix)) {
            return -1;
        }
        try {
            int slot = Integer.parseInt(path.substring(prefix.length()));
            return SlotKeys.isValid(slot) ? slot : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
