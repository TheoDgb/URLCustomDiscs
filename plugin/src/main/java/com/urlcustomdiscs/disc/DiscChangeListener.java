package com.urlcustomdiscs.disc;

/**
 * Notified by {@link DiscService} after a change is saved, so the rest of the plugin can react
 * (stop jukeboxes, refresh copies, later rebuild the resource pack) without the service knowing about it.
 */
public interface DiscChangeListener {

    /** A new disc was created. */
    default void onDiscCreated(Disc disc) {
    }

    /** An existing disc got new audio (same id, same slot). */
    default void onDiscReplaced(Disc disc) {
    }

    /** A disc got a new name. {@code overwritten} is the disc that had this name and was deleted, or null. */
    default void onDiscRenamed(Disc disc, Disc overwritten) {
    }

    default void onDiscDeleted(Disc disc) {
    }
}
