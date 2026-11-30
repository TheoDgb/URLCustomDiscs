package com.urlcustomdiscs.jukebox;

/**
 * The names derived from a jukebox slot, shared by the plugin (registry, items) and by the pack builders
 * (self-hosted and API), so the packs and the game cannot drift apart:
 * <ul>
 *   <li>jukebox song, sound event and item model: {@code urlcustomdiscs:slot_N}</li>
 *   <li>translations: {@code urlcustomdiscs.slot.N} (Now Playing) and {@code urlcustomdiscs.slot.N.name} (item)</li>
 * </ul>
 * Free of any Minecraft dependency: the Paper-typed versions are in the plugin's {@code JukeboxSlots}.
 */
public final class SlotKeys {

    public static final String NAMESPACE = "urlcustomdiscs";
    public static final int SLOT_COUNT = 512;

    /** Shown on Bedrock (which cannot read our translations) for slots that were empty at startup. */
    public static final String GENERIC_NAME = "Custom disc";

    private SlotKeys() {
    }

    public static boolean isValid(int slot) {
        return slot >= 0 && slot < SLOT_COUNT;
    }

    /** {@code slot_N}: path of the jukebox song, sound event and item model. */
    public static String path(int slot) {
        return "slot_" + slot;
    }

    /** {@code urlcustomdiscs:slot_N} */
    public static String key(int slot) {
        return NAMESPACE + ":" + path(slot);
    }

    /** Now Playing translation key. */
    public static String descriptionKey(int slot) {
        return NAMESPACE + ".slot." + slot;
    }

    /** Item name translation key. */
    public static String nameKey(int slot) {
        return descriptionKey(slot) + ".name";
    }

    /**
     * Bedrock shows the Now Playing text through its own translation system, where "%" starts a
     * placeholder and is swallowed ("No Surprises%100" became "No Surprises100"). The full-width
     * percent sign looks the same and is left alone.
     */
    public static String bedrockSafe(String text) {
        return text.replace('%', '％');
    }
}
