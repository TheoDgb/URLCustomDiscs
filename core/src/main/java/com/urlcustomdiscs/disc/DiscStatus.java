package com.urlcustomdiscs.disc;

/**
 * Where a disc is in its creation. Stored on disk so a crash during a creation
 * leaves a visible PENDING disc instead of a silent half-finished one.
 */
public enum DiscStatus {
    /** Audio is being downloaded, converted or added to the pack. */
    PENDING,
    /** Playable. */
    READY,
    /** The last creation attempt failed. */
    FAILED
}
