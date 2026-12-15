package com.urlcustomdiscs.item;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.jukebox.JukeboxSlots;
import com.urlcustomdiscs.jukebox.SlotKeys;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.JukeboxPlayableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Builds and reads disc items: a real music disc that Minecraft plays itself.
 * <ul>
 *   <li>jukebox_playable → the disc's slot song (sound from the resource pack)</li>
 *   <li>custom_model_data → 1000000 + slot: Paper 1.21 to 1.21.5 cannot always set an item_model, the pack's
 *       legacy overlay shows our model for it (see core's JavaPackBuilder)</li>
 *   <li>item_name → translated by the Java pack, real name as fallback for Bedrock</li>
 *   <li>PDC disc_id → how the plugin recognizes the item, even after its slot is reused</li>
 * </ul>
 * Paper 1.21 to 1.21.2 have no data component API: everything goes through ItemMeta.
 */
public final class DiscItemFactory {

    private static final String SLOT_PREFIX = "slot_";

    private final NamespacedKey discIdKey;

    public DiscItemFactory(Plugin plugin) {
        this.discIdKey = new NamespacedKey(plugin, "disc_id");
    }

    public ItemStack create(Disc disc) {
        ItemStack item = new ItemStack(Material.MUSIC_DISC_13);
        ItemMeta meta = item.getItemMeta();
        JukeboxPlayableComponent playable = meta.getJukeboxPlayable();
        playable.setSongKey(JukeboxSlots.songKey(disc.slot()));
        meta.setJukeboxPlayable(playable);
        meta.setCustomModelData(SlotKeys.legacyModelData(disc.slot()));
        meta.itemName(JukeboxSlots.itemName(disc.slot(), disc.displayName()));
        meta.getPersistentDataContainer().set(discIdKey, PersistentDataType.STRING, disc.id());
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Copy of a disc that can no longer play: no song, default look, the given name.
     * The disc id is kept so {@code /customdisc info} can still say which disc it was.
     */
    public ItemStack neutralize(ItemStack item, Component name) {
        ItemStack copy = item.clone();
        ItemMeta meta = copy.getItemMeta();
        meta.setCustomModelData(null);
        meta.itemName(name);
        copy.setItemMeta(meta);
        return withoutSong(copy);
    }

    /** Internal id stored on the item, empty if it is not one of our discs. */
    public Optional<String> discIdOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return Optional.empty();
        }
        return Optional.ofNullable(item.getItemMeta().getPersistentDataContainer().get(discIdKey, PersistentDataType.STRING));
    }

    /** Slot the item plays when inserted in a jukebox, empty if it does not play one of our slots. */
    public OptionalInt slotOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return OptionalInt.empty();
        }
        ItemMeta meta = item.getItemMeta();
        if (!meta.hasJukeboxPlayable()) {
            return OptionalInt.empty();
        }
        NamespacedKey key = meta.getJukeboxPlayable().getSongKey();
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

    /**
     * Removes the jukebox_playable component. ItemMeta cannot: without one of its own, a music disc falls back to
     * its default song ("13"). Paper 1.21 to 1.21.2 have no API for it, so this goes through Minecraft's own
     * ItemStack#remove (Mojang names at runtime since Paper 1.20.5). If that ever fails, the copy keeps the
     * vanilla song of its base disc, which is harmless.
     */
    private static ItemStack withoutSong(ItemStack item) {
        try {
            Class<?> craftItemStack = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            Object handle = craftItemStack.getMethod("asNMSCopy", ItemStack.class).invoke(null, item);
            Class<?> components = Class.forName("net.minecraft.core.component.DataComponents");
            Field jukeboxPlayable = components.getField("JUKEBOX_PLAYABLE");
            Class<?> componentType = Class.forName("net.minecraft.core.component.DataComponentType");
            Method remove = handle.getClass().getMethod("remove", componentType);
            remove.invoke(handle, jukeboxPlayable.get(null));
            return (ItemStack) craftItemStack.getMethod("asBukkitCopy", handle.getClass()).invoke(null, handle);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return item;
        }
    }
}
