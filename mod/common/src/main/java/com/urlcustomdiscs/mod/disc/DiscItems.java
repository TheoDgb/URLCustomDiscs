package com.urlcustomdiscs.mod.disc;

import com.urlcustomdiscs.jukebox.SlotKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.EitherHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;

import java.util.Optional;
import java.util.OptionalInt;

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
    private static final String SLOT_PREFIX = "slot_";

    private DiscItems() {
    }

    /** {@code registries}: the server's, where the slot songs are loaded (e.g. {@code server.registryAccess()}). */
    public static ItemStack create(HolderLookup.Provider registries, String discId, int slot, String displayName) {
        var song = registries.lookupOrThrow(Registries.JUKEBOX_SONG).getOrThrow(ModSlots.songKey(slot));
        ItemStack item = new ItemStack(Items.MUSIC_DISC_13);
        item.set(DataComponents.JUKEBOX_PLAYABLE, new JukeboxPlayable(new EitherHolder<>(song), true));
        // Before 1.21.4 there are no item model definitions: custom_model_data, and the legacy overlay of the pack
        // (or the mod's own assets in client mode) shows our model for it.
        item.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(SlotKeys.legacyModelData(slot)));
        // A copy made by a 1.21.4+ version of the mod points to urlcustomdiscs:slot_N, a model 1.21.2 and 1.21.3 lack:
        // back to the base disc's own model. (Removing the component would leave the item with no model at all.)
        resetItemModel(item);
        item.set(DataComponents.ITEM_NAME, ModSlots.itemName(slot, displayName));
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> {
            var data = tag.getCompound(DATA_KEY); // before 1.21.5: an empty tag when absent
            data.putString(DISC_ID, discId);
            tag.put(DATA_KEY, data);
        });
        return item;
    }

    /** Slot the item plays when inserted in a jukebox, empty if it does not play one of our slots. */
    public static OptionalInt slotOf(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return OptionalInt.empty();
        }
        JukeboxPlayable playable = item.get(DataComponents.JUKEBOX_PLAYABLE);
        if (playable == null) {
            return OptionalInt.empty();
        }
        // An EitherHolder (a holder or only its key), whose key is all we need. Before 1.21.5, key() is the key
        // itself, not an Optional.
        return Optional.ofNullable(playable.song().key()).map(key -> {
            ResourceLocation id = key.location();
            if (!SlotKeys.NAMESPACE.equals(id.getNamespace()) || !id.getPath().startsWith(SLOT_PREFIX)) {
                return OptionalInt.empty();
            }
            try {
                int slot = Integer.parseInt(id.getPath().substring(SLOT_PREFIX.length()));
                return slot >= 0 && slot < SlotKeys.SLOT_COUNT ? OptionalInt.of(slot) : OptionalInt.empty();
            } catch (NumberFormatException e) {
                return OptionalInt.empty();
            }
        }).orElse(OptionalInt.empty());
    }

    /**
     * Turns a copy of a deleted disc into a disc that can no longer play: no song, default look, the given
     * name. The disc id stays, so {@code /customdisc info} can still say which disc it was.
     */
    public static void neutralize(ItemStack item, Component name) {
        item.remove(DataComponents.JUKEBOX_PLAYABLE);
        item.remove(DataComponents.CUSTOM_MODEL_DATA);
        resetItemModel(item);
        item.set(DataComponents.ITEM_NAME, name);
    }

    /** Points an existing copy to its disc's current slot and name (same as {@link #create}, in place). */
    public static void update(HolderLookup.Provider registries, ItemStack item, int slot, String displayName) {
        var song = registries.lookupOrThrow(Registries.JUKEBOX_SONG).getOrThrow(ModSlots.songKey(slot));
        item.set(DataComponents.JUKEBOX_PLAYABLE, new JukeboxPlayable(new EitherHolder<>(song), true));
        // Before 1.21.4 there are no item model definitions: custom_model_data, and the legacy overlay of the pack
        // (or the mod's own assets in client mode) shows our model for it.
        item.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(SlotKeys.legacyModelData(slot)));
        // A copy made by a 1.21.4+ version of the mod points to urlcustomdiscs:slot_N, a model 1.21.2 and 1.21.3 lack:
        // back to the base disc's own model. (Removing the component would leave the item with no model at all.)
        resetItemModel(item);
        item.set(DataComponents.ITEM_NAME, ModSlots.itemName(slot, displayName));
    }

    private static void resetItemModel(ItemStack item) {
        item.set(DataComponents.ITEM_MODEL, item.getItem().components().get(DataComponents.ITEM_MODEL));
    }

    /** Whether the item already shows this name. */
    public static boolean hasName(ItemStack item, int slot, String displayName) {
        return ModSlots.itemName(slot, displayName).equals(item.get(DataComponents.ITEM_NAME));
    }

    /**
     * A full inventory: the disc lands at the player's feet, for them alone to pick up. (Not Player.drop, whose
     * signature changes between Minecraft versions.)
     */
    public static void dropAt(ServerPlayer player, ItemStack item) {
        ItemEntity entity = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), item);
        entity.setNoPickUpDelay();
        entity.setTarget(player.getUUID());
        player.level().addFreshEntity(entity);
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
        // Before 1.21.5, NBT getters return "" (or an empty tag) when absent, not an Optional.
        String id = data.copyTag().getCompound(DATA_KEY).getString(DISC_ID);
        return id.isEmpty() ? Optional.empty() : Optional.of(id);
    }
}
