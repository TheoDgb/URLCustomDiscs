package com.urlcustomdiscs.item;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.jukebox.JukeboxSlots;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.JukeboxPlayable;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import org.bukkit.JukeboxSong;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Builds and reads disc items: a real music disc that Minecraft plays itself.
 * <ul>
 *   <li>jukebox_playable → the disc's slot song (sound from the resource pack)</li>
 *   <li>item_model → the slot's model (texture from the Java pack, mapped by Geyser for Bedrock)</li>
 *   <li>item_name → translated by the Java pack, real name as fallback for Bedrock</li>
 *   <li>PDC disc_id → how the plugin recognizes the item, even after its slot is reused</li>
 * </ul>
 */
@SuppressWarnings("UnstableApiUsage")
public final class DiscItemFactory {

    private static final String SLOT_PREFIX = "slot_";

    private final NamespacedKey discIdKey;

    public DiscItemFactory(Plugin plugin) {
        this.discIdKey = new NamespacedKey(plugin, "disc_id");
    }

    public ItemStack create(Disc disc) {
        JukeboxSong song = songs().getOrThrow(JukeboxSlots.songKey(disc.slot()));

        ItemStack item = ItemStack.of(Material.MUSIC_DISC_13);
        item.setData(DataComponentTypes.JUKEBOX_PLAYABLE, JukeboxPlayable.jukeboxPlayable(song).build());
        item.setData(DataComponentTypes.ITEM_MODEL, JukeboxSlots.itemModelKey(disc.slot()));
        item.setData(DataComponentTypes.ITEM_NAME, JukeboxSlots.itemName(disc.slot(), disc.displayName()));
        item.editPersistentDataContainer(pdc -> pdc.set(discIdKey, PersistentDataType.STRING, disc.id()));
        return item;
    }

    /**
     * Copy of a disc that can no longer play: no song, default look, the given name.
     * The disc id is kept so {@code /customdisc info} can still say which disc it was.
     */
    public ItemStack neutralize(ItemStack item, Component name) {
        ItemStack copy = item.clone();
        copy.unsetData(DataComponentTypes.JUKEBOX_PLAYABLE);
        copy.resetData(DataComponentTypes.ITEM_MODEL);
        copy.setData(DataComponentTypes.ITEM_NAME, name);
        return copy;
    }

    /** Internal id stored on the item, empty if it is not one of our discs. */
    public Optional<String> discIdOf(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(item.getPersistentDataContainer().get(discIdKey, PersistentDataType.STRING));
    }

    /** Slot the item plays when inserted in a jukebox, empty if it does not play one of our slots. */
    public OptionalInt slotOf(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return OptionalInt.empty();
        }
        JukeboxPlayable playable = item.getData(DataComponentTypes.JUKEBOX_PLAYABLE);
        if (playable == null) {
            return OptionalInt.empty();
        }
        NamespacedKey key = songs().getKey(playable.jukeboxSong());
        if (key == null || !JukeboxSlots.NAMESPACE.equals(key.getNamespace()) || !key.getKey().startsWith(SLOT_PREFIX)) {
            return OptionalInt.empty();
        }
        try {
            int slot = Integer.parseInt(key.getKey().substring(SLOT_PREFIX.length()));
            return JukeboxSlots.isValid(slot) ? OptionalInt.of(slot) : OptionalInt.empty();
        } catch (NumberFormatException e) {
            return OptionalInt.empty();
        }
    }

    private static Registry<JukeboxSong> songs() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.JUKEBOX_SONG);
    }
}
