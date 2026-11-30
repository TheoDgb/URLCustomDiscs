package com.urlcustomdiscs.disc;

import com.urlcustomdiscs.disc.storage.DiscStore;
import com.urlcustomdiscs.disc.storage.StoredDiscs;
import com.urlcustomdiscs.jukebox.JukeboxSlots;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * In-memory list of discs, saved to data/discs.json after every change.
 * Only {@link DiscService} should modify it: the business rules live there.
 */
public final class DiscRepository {

    private final DiscStore store;
    private final Logger logger;
    private final Map<String, Disc> byId = new LinkedHashMap<>();
    private final Set<Integer> everUsedSlots = new TreeSet<>();

    public DiscRepository(DiscStore store, Logger logger) {
        this.store = store;
        this.logger = logger;
    }

    /** Loads the file, skipping (and logging) any entry that is broken or conflicts with another. */
    public synchronized void load() throws IOException {
        StoredDiscs data = store.load();
        byId.clear();
        everUsedSlots.clear();

        Set<Integer> takenSlots = new HashSet<>();
        Set<String> takenNames = new HashSet<>();
        for (Disc disc : data.discs()) {
            String problem = validate(disc, takenSlots, takenNames);
            if (problem != null) {
                logger.warn("Skipping a disc in {}: {} ({})", DiscStore.RELATIVE_PATH, problem, disc);
                continue;
            }
            byId.put(disc.id(), disc);
            takenSlots.add(disc.slot());
            takenNames.add(DiscNames.comparisonKey(disc.displayName()));
        }
        for (Integer slot : data.everUsedSlots()) {
            if (slot != null && JukeboxSlots.isValid(slot)) {
                everUsedSlots.add(slot);
            }
        }
        everUsedSlots.addAll(takenSlots);
        logger.info("Loaded {} custom disc(s).", byId.size());
    }

    public synchronized Optional<Disc> findById(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public synchronized Optional<Disc> findByName(String displayName) {
        String key = DiscNames.comparisonKey(displayName);
        return byId.values().stream()
                .filter(disc -> DiscNames.comparisonKey(disc.displayName()).equals(key))
                .findFirst();
    }

    public synchronized boolean containsId(String id) {
        return byId.containsKey(id);
    }

    /** All discs, sorted by name. */
    public synchronized List<Disc> all() {
        List<Disc> discs = new ArrayList<>(byId.values());
        discs.sort(Comparator.comparing(disc -> DiscNames.comparisonKey(disc.displayName())));
        return discs;
    }

    public synchronized Set<Integer> usedSlots() {
        Set<Integer> slots = new HashSet<>();
        byId.values().forEach(disc -> slots.add(disc.slot()));
        return slots;
    }

    public synchronized Set<Integer> everUsedSlots() {
        return Set.copyOf(everUsedSlots);
    }

    /** Adds or replaces a disc (matched by id) and saves. */
    public synchronized void put(Disc disc) {
        byId.put(disc.id(), disc);
        everUsedSlots.add(disc.slot());
        save();
    }

    /** Removes a disc and saves. Its slot becomes free. */
    public synchronized void remove(String id) {
        byId.remove(id);
        save();
    }

    private void save() {
        try {
            store.save(new StoredDiscs(
                    StoredDiscs.CURRENT_FORMAT_VERSION,
                    List.copyOf(byId.values()),
                    List.copyOf(everUsedSlots)));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save " + store.file(), e);
        }
    }

    private static String validate(Disc disc, Set<Integer> takenSlots, Set<String> takenNames) {
        if (disc == null) {
            return "empty entry";
        }
        if (disc.id() == null || disc.id().isBlank() || disc.displayName() == null || disc.displayName().isBlank()) {
            return "missing id or name";
        }
        if (disc.mode() == null || disc.status() == null || disc.createdAt() == null || disc.updatedAt() == null) {
            return "missing field";
        }
        if (!JukeboxSlots.isValid(disc.slot())) {
            return "invalid slot";
        }
        if (takenSlots.contains(disc.slot())) {
            return "slot already used by another disc";
        }
        if (takenNames.contains(DiscNames.comparisonKey(disc.displayName()))) {
            return "name already used by another disc";
        }
        return null;
    }
}
