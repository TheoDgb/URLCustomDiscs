package com.urlcustomdiscs.jukebox;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;

/**
 * The pool of jukebox song slots declared at every startup (datapack, see SlotDatapack). Each disc owns one slot.
 * Paper-typed views of {@link SlotKeys}, which holds the names shared with the pack builders.
 */
public final class JukeboxSlots {

    public static final String NAMESPACE = SlotKeys.NAMESPACE;
    public static final int SLOT_COUNT = SlotKeys.SLOT_COUNT;
    public static final String GENERIC_NAME = SlotKeys.GENERIC_NAME;

    /**
     * Same very long length for every slot: Minecraft cuts the sound when it runs out, and the
     * real length of a future disc is unknown at startup. The plugin stops the jukebox at the real end.
     */
    public static final float SLOT_LENGTH_SECONDS = 24 * 60 * 60;

    private JukeboxSlots() {
    }

    public static boolean isValid(int slot) {
        return SlotKeys.isValid(slot);
    }

    /** Key of the slot's jukebox song (urlcustomdiscs:slot_N). */
    public static NamespacedKey songKey(int slot) {
        return new NamespacedKey(SlotKeys.NAMESPACE, SlotKeys.path(slot));
    }

    public static Key soundKey(int slot) {
        return slotKey(slot);
    }

    /** Item name: translated by the Java pack, {@code fallback} on Bedrock and without the pack. */
    public static Component itemName(int slot, String fallback) {
        return Component.translatable()
                .key(SlotKeys.nameKey(slot))
                .fallback(fallback)
                .build();
    }

    private static Key slotKey(int slot) {
        return Key.key(SlotKeys.NAMESPACE, SlotKeys.path(slot));
    }
}
