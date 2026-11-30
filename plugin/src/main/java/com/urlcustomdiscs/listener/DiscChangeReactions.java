package com.urlcustomdiscs.listener;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscChangeListener;
import com.urlcustomdiscs.item.DiscItemRefresher;
import com.urlcustomdiscs.jukebox.JukeboxPlaybacks;

/**
 * What happens in game when a disc changes: jukeboxes playing the old version stop,
 * and the copies held by online players are refreshed. Must run on the main thread.
 */
public final class DiscChangeReactions implements DiscChangeListener {

    private final JukeboxPlaybacks playbacks;
    private final DiscItemRefresher refresher;

    public DiscChangeReactions(JukeboxPlaybacks playbacks, DiscItemRefresher refresher) {
        this.playbacks = playbacks;
        this.refresher = refresher;
    }

    @Override
    public void onDiscCreated(Disc disc) {
        // A new disc can reuse the id of a deleted one: its neutralized copies come back to life.
        refresher.refreshOnlinePlayers();
    }

    @Override
    public void onDiscReplaced(Disc disc) {
        playbacks.stopDisc(disc.id());
        refresher.refreshOnlinePlayers();
    }

    @Override
    public void onDiscRenamed(Disc disc, Disc overwritten) {
        if (overwritten != null) {
            playbacks.stopDisc(overwritten.id());
        }
        refresher.refreshOnlinePlayers();
    }

    @Override
    public void onDiscDeleted(Disc disc) {
        playbacks.stopDisc(disc.id());
        refresher.refreshOnlinePlayers();
    }
}
