package com.urlcustomdiscs.item;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Tells whether an item is one of our discs, and whether it is still correct. */
public final class DiscItemInspector {

    public enum State {
        /** Not related to the plugin (vanilla disc, other item, or an already neutralized copy). */
        NOT_OURS,
        /** Plays the right slot. Its name may still be outdated: see {@link Result#nameOutdated()}. */
        VALID,
        /** Its disc exists but the item points to another slot: it would play the wrong song. */
        WRONG_SLOT,
        /** Plays one of our slots but belongs to no existing disc (deleted disc, prototype item…). */
        INVALID
    }

    /** @param disc the disc this item belongs to, null for NOT_OURS and INVALID. */
    public record Result(State state, Disc disc, boolean nameOutdated) {
        public boolean playsWrongSong() {
            return state == State.WRONG_SLOT || state == State.INVALID;
        }
    }

    private static final Result NOT_OURS = new Result(State.NOT_OURS, null, false);
    private static final Result INVALID = new Result(State.INVALID, null, false);

    private final DiscItemFactory items;
    private final DiscService discs;

    public DiscItemInspector(DiscItemFactory items, DiscService discs) {
        this.items = items;
        this.discs = discs;
    }

    public Result inspect(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return NOT_OURS;
        }
        OptionalInt slot = items.slotOf(item);
        Optional<Disc> disc = items.discIdOf(item).flatMap(discs::findById);

        if (disc.isEmpty()) {
            // Playing one of our slots without a disc behind it is wrong; not playing at all is harmless.
            return slot.isPresent() ? INVALID : NOT_OURS;
        }
        if (slot.isEmpty() || slot.getAsInt() != disc.get().slot()) {
            // Includes a neutralized copy whose name was reused by a new disc: it comes back to life.
            return new Result(State.WRONG_SLOT, disc.get(), true);
        }
        return new Result(State.VALID, disc.get(), !hasName(item, disc.get().displayName()));
    }

    private static boolean hasName(ItemStack item, String displayName) {
        // Paper 1.21 to 1.21.2 have no data component API: the item name through ItemMeta.
        if (!item.hasItemMeta() || !item.getItemMeta().hasItemName()) {
            return false;
        }
        Component name = item.getItemMeta().itemName();
        return name instanceof TranslatableComponent translatable
                && Objects.equals(translatable.fallback(), displayName);
    }
}
