package com.urlcustomdiscs.disc;

import com.urlcustomdiscs.jukebox.JukeboxSlots;

import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Business rules for discs (see "Identité des disques" in the spec):
 * <ul>
 *   <li>a disc is identified by its display name, case and extra spaces ignored;</li>
 *   <li>creating an existing name overwrites it and keeps its id and slot;</li>
 *   <li>renaming keeps the id; renaming onto an existing name deletes that other disc.</li>
 * </ul>
 * Permission checks are not done here: commands check them before calling the service.
 */
public final class DiscService {

    public record SaveResult(Disc disc, boolean replaced) {
    }

    /** @param overwritten the disc that had the new name and was deleted, or null. */
    public record RenameResult(Disc disc, Disc overwritten) {
    }

    private final DiscRepository repository;
    private final Clock clock;
    private final List<DiscChangeListener> listeners = new CopyOnWriteArrayList<>();

    public DiscService(DiscRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void addListener(DiscChangeListener listener) {
        listeners.add(listener);
    }

    public Optional<Disc> findByName(String name) {
        return DiscNames.clean(name).flatMap(repository::findByName);
    }

    public Optional<Disc> findById(String id) {
        return repository.findById(id);
    }

    public List<Disc> all() {
        return repository.all();
    }

    /**
     * The id and slot {@link #createOrReplace} would give this name now, without saving anything.
     * API mode sends them to the API before the audio is converted, and saves the disc only once it is.
     *
     * @param replaces true when a disc already has this name (it keeps its id and slot).
     */
    public record Reservation(String id, int slot, boolean replaces) {
    }

    public Reservation reserve(String rawName) throws DiscException {
        String name = DiscNames.clean(rawName).orElseThrow(() -> new DiscException(DiscException.Reason.INVALID_NAME));
        Optional<Disc> existing = repository.findByName(name);
        if (existing.isPresent()) {
            return new Reservation(existing.get().id(), existing.get().slot(), true);
        }
        int slot = SlotAllocator.allocate(repository.usedSlots(), repository.everUsedSlots(), JukeboxSlots.SLOT_COUNT)
                .orElseThrow(() -> new DiscException(DiscException.Reason.NO_FREE_SLOT));
        return new Reservation(newId(name), slot, false);
    }

    /** Creates a disc, or overwrites the disc that already has this name. */
    public SaveResult createOrReplace(String rawName, AudioMode mode, double durationSeconds, DiscStatus status, UUID creator)
            throws DiscException {
        return createOrReplace(rawName, mode, durationSeconds, status, creator, null);
    }

    /**
     * Same, but a new disc takes the id and slot of {@code reservation} when they are still free, so it
     * matches what was sent to the API. (Overwriting keeps the existing disc's id and slot anyway.)
     */
    public SaveResult createOrReplace(String rawName, AudioMode mode, double durationSeconds, DiscStatus status, UUID creator,
                                      Reservation reservation) throws DiscException {
        String name = DiscNames.clean(rawName).orElseThrow(() -> new DiscException(DiscException.Reason.INVALID_NAME));
        Instant now = clock.instant();

        Optional<Disc> existing = repository.findByName(name);
        if (existing.isPresent()) {
            Disc updated = existing.get().withAudio(name, mode, durationSeconds, status, now);
            repository.put(updated);
            listeners.forEach(listener -> listener.onDiscReplaced(updated));
            return new SaveResult(updated, true);
        }

        if (reservation != null && !reservation.replaces() && !repository.containsId(reservation.id())
                && !repository.usedSlots().contains(reservation.slot())) {
            Disc created = new Disc(reservation.id(), name, mode, reservation.slot(), durationSeconds, creator, status, now, now);
            repository.put(created);
            listeners.forEach(listener -> listener.onDiscCreated(created));
            return new SaveResult(created, false);
        }
        int slot = SlotAllocator.allocate(repository.usedSlots(), repository.everUsedSlots(), JukeboxSlots.SLOT_COUNT)
                .orElseThrow(() -> new DiscException(DiscException.Reason.NO_FREE_SLOT));
        Disc created = new Disc(newId(name), name, mode, slot, durationSeconds, creator, status, now, now);
        repository.put(created);
        listeners.forEach(listener -> listener.onDiscCreated(created));
        return new SaveResult(created, false);
    }

    /** Changes the display name. The id and slot never change. */
    public RenameResult rename(Disc disc, String rawNewName) throws DiscException {
        String newName = DiscNames.clean(rawNewName).orElseThrow(() -> new DiscException(DiscException.Reason.INVALID_NAME));

        Disc overwritten = repository.findByName(newName)
                .filter(other -> !other.id().equals(disc.id()))
                .orElse(null);
        if (overwritten != null) {
            repository.remove(overwritten.id());
        }

        Disc renamed = disc.withDisplayName(newName, clock.instant());
        repository.put(renamed);
        listeners.forEach(listener -> listener.onDiscRenamed(renamed, overwritten));
        return new RenameResult(renamed, overwritten);
    }

    /** Deletes a disc. Its slot is free again. */
    public void delete(Disc disc) {
        repository.remove(disc.id());
        listeners.forEach(listener -> listener.onDiscDeleted(disc));
    }

    /** "No Surprises" → "no_surprises", then "no_surprises_2"… if taken; random id when the name has no usable character. */
    private String newId(String displayName) {
        String base = DiscNames.slug(displayName);
        if (base.isEmpty()) {
            String id;
            do {
                byte[] bytes = new byte[3];
                ThreadLocalRandom.current().nextBytes(bytes);
                id = "disc_" + HexFormat.of().formatHex(bytes);
            } while (repository.containsId(id));
            return id;
        }
        if (!repository.containsId(base)) {
            return base;
        }
        int suffix = 2;
        while (repository.containsId(base + "_" + suffix)) {
            suffix++;
        }
        return base + "_" + suffix;
    }
}
