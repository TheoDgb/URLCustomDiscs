package com.urlcustomdiscs.mod.disc;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.component.CustomData;

import java.util.Optional;

/**
 * Builds disc items: a real music disc that Minecraft plays itself, readable by vanilla clients.
 * <ul>
 *   <li>jukebox_playable → the disc's slot song (sound from the resource pack)</li>
 *   <li>item_model → the slot's model (texture from the Java pack)</li>
 *   <li>item_name → translated by the Java pack, real name as fallback</li>
 *   <li>custom_data urlcustomdiscs.disc_id → how the mod recognizes the item, even after its slot is reused</li>
 * </ul>
 */
public final class DiscItems {

    private static final String DATA_KEY = "urlcustomdiscs";
    private static final String DISC_ID = "disc_id";

    private DiscItems() {
    }

    /** {@code registries}: the server's, where the slot songs are loaded (e.g. {@code server.registryAccess()}). */
    public static ItemStack create(HolderLookup.Provider registries, String discId, int slot, String displayName) {
        var song = registries.lookupOrThrow(Registries.JUKEBOX_SONG).getOrThrow(ModSlots.songKey(slot));
        ItemStack item = new ItemStack(Items.MUSIC_DISC_13);
        item.set(DataComponents.JUKEBOX_PLAYABLE, new JukeboxPlayable(song));
        item.set(DataComponents.ITEM_MODEL, ModSlots.id(slot));
        item.set(DataComponents.ITEM_NAME, ModSlots.itemName(slot, displayName));
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> {
            var data = tag.getCompoundOrEmpty(DATA_KEY);
            data.putString(DISC_ID, discId);
            tag.put(DATA_KEY, data);
        });
        return item;
    }

    /** Internal id stored on the item, empty if it is not one of our discs. */
    public static Optional<String> discIdOf(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return Optional.empty();
        }
        CustomData data = item.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return Optional.empty();
        }
        return data.copyTag().getCompoundOrEmpty(DATA_KEY).getString(DISC_ID);
    }
}
