package com.urlcustomdiscs.pack;

import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscChangeListener;

/**
 * Keeps the library and the pack in line with the disc list after a rename or a deletion.
 * Creations and overwrites are handled by the creation flow, which must store the audio first.
 */
public final class PackReactions implements DiscChangeListener {

    private final PackService packs;
    private final AudioLibrary library;

    public PackReactions(PackService packs, AudioLibrary library) {
        this.packs = packs;
        this.library = library;
    }

    @Override
    public void onDiscRenamed(Disc disc, Disc overwritten) {
        if (overwritten != null) {
            packs.run(() -> library.delete(overwritten.id()));
        }
        packs.requestBuild();
    }

    @Override
    public void onDiscDeleted(Disc disc) {
        packs.run(() -> library.delete(disc.id()));
        packs.requestBuild();
    }
}
