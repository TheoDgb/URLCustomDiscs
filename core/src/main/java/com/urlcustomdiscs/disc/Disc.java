package com.urlcustomdiscs.disc;

import java.time.Instant;
import java.util.UUID;

/**
 * A custom disc. Immutable: every change returns a new instance.
 *
 * @param id              internal identifier, used in file paths and resource pack ids. Never changes.
 * @param displayName     name shown to players, any characters.
 * @param mode            mono or stereo.
 * @param slot            jukebox song slot (0 to {@code SlotKeys.SLOT_COUNT - 1}).
 * @param durationSeconds real length of the audio, 0 if unknown.
 * @param creator         player who created it, null if created from the console.
 * @param status          creation status.
 * @param createdAt       first creation.
 * @param updatedAt       last overwrite or rename.
 */
public record Disc(
        String id,
        String displayName,
        AudioMode mode,
        int slot,
        double durationSeconds,
        UUID creator,
        DiscStatus status,
        Instant createdAt,
        Instant updatedAt
) {

    public Disc withDisplayName(String newDisplayName, Instant now) {
        return new Disc(id, newDisplayName, mode, slot, durationSeconds, creator, status, createdAt, now);
    }

    /** New audio for the same disc: same id, same slot, same creator. */
    public Disc withAudio(String newDisplayName, AudioMode newMode, double newDuration, DiscStatus newStatus, Instant now) {
        return new Disc(id, newDisplayName, newMode, slot, newDuration, creator, newStatus, createdAt, now);
    }
}
