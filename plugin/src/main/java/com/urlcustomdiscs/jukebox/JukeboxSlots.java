package com.urlcustomdiscs.jukebox;

import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.JukeboxSong;

/**
 * The pool of jukebox song slots registered at every startup. Each disc owns one slot.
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

    public static TypedKey<JukeboxSong> songKey(int slot) {
        return TypedKey.create(RegistryKey.JUKEBOX_SONG, slotKey(slot));
    }

    public static Key soundKey(int slot) {
        return slotKey(slot);
    }

    public static Key itemModelKey(int slot) {
        return slotKey(slot);
    }

    /** Now Playing text: translated by the Java pack, {@code fallback} on Bedrock and without the pack. */
    public static Component description(int slot, String fallback) {
        return Component.translatable()
                .key(SlotKeys.descriptionKey(slot))
                .fallback(SlotKeys.bedrockSafe(fallback))
                .build();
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
