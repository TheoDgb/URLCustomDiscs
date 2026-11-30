package com.urlcustomdiscs.remote;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscChangeListener;

/**
 * API mode: a rename or a deletion only changes the disc list, so the API rebuilds the packs from the new list.
 * Creations and overwrites already went through the API.
 */
public final class ApiPackReactions implements DiscChangeListener {

    private final ApiSync sync;

    public ApiPackReactions(ApiSync sync) {
        this.sync = sync;
    }

    @Override
    public void onDiscRenamed(Disc disc, Disc overwritten) {
        sync.requestSync();
    }

    @Override
    public void onDiscDeleted(Disc disc) {
        sync.requestSync();
    }
}
