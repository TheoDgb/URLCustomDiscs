package com.urlcustomdiscs.disc.storage;

import com.urlcustomdiscs.disc.Disc;

import java.util.List;

/**
 * Content of data/discs.json.
 *
 * @param formatVersion  version of this file's layout, for future migrations.
 * @param discs          every disc.
 * @param everUsedSlots  every slot that has held a disc at some point, so new discs prefer untouched slots.
 */
public record StoredDiscs(int formatVersion, List<Disc> discs, List<Integer> everUsedSlots) {

    public static final int CURRENT_FORMAT_VERSION = 1;

    public static StoredDiscs empty() {
        return new StoredDiscs(CURRENT_FORMAT_VERSION, List.of(), List.of());
    }
}
