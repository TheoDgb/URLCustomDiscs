package com.urlcustomdiscs.disc;

import java.util.OptionalInt;
import java.util.Set;

/**
 * Picks a slot for a new disc: the lowest never-used slot first, so a freed slot is reused
 * only once every other slot has been used. That keeps old copies of deleted discs from
 * pointing at a new disc for as long as possible.
 */
public final class SlotAllocator {

    private SlotAllocator() {
    }

    public static OptionalInt allocate(Set<Integer> usedSlots, Set<Integer> everUsedSlots, int slotCount) {
        for (int slot = 0; slot < slotCount; slot++) {
            if (!everUsedSlots.contains(slot) && !usedSlots.contains(slot)) {
                return OptionalInt.of(slot);
            }
        }
        for (int slot = 0; slot < slotCount; slot++) {
            if (!usedSlots.contains(slot)) {
                return OptionalInt.of(slot);
            }
        }
        return OptionalInt.empty();
    }
}
