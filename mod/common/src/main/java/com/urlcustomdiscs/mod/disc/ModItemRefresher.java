package com.urlcustomdiscs.mod.disc;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.message.ModMessages;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Brings disc copies up to date (plugin: DiscItemRefresher): new name after a rename, right slot, and
 * neutralized copies of deleted discs. Run wherever copies show up: join, opening a container, pickup, and
 * right after a disc changes. Items are changed in place; open menus send the change to the client.
 * Server thread only.
 */
public final class ModItemRefresher {

    private final DiscService discs;
    private final ModMessages messages;

    public ModItemRefresher(DiscService discs, ModMessages messages) {
        this.discs = discs;
        this.messages = messages;
    }

    /** True if the item was changed. */
    public boolean refresh(HolderLookup.Provider registries, ItemStack item) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        OptionalInt slot = DiscItems.slotOf(item);
        Optional<Disc> disc = DiscItems.discIdOf(item).flatMap(discs::findById);
        if (disc.isEmpty()) {
            if (slot.isEmpty()) {
                // Not ours, or already neutralized: not playing at all is harmless.
                return false;
            }
            // Plays one of our slots without a disc behind it: it would play another disc's song.
            DiscItems.neutralize(item, messages.getNative(MessageKey.ITEM_DELETED_NAME));
            return true;
        }
        Disc current = disc.get();
        boolean rightSlot = slot.isPresent() && slot.getAsInt() == current.slot();
        if (rightSlot && DiscItems.hasName(item, current.slot(), current.displayName())) {
            return false;
        }
        // Wrong slot includes a neutralized copy whose disc id came back with a new disc: it comes back to life.
        DiscItems.update(registries, item, current.slot(), current.displayName());
        return true;
    }

    public boolean refresh(HolderLookup.Provider registries, Container container) {
        boolean changed = false;
        for (int i = 0; i < container.getContainerSize(); i++) {
            changed |= refresh(registries, container.getItem(i));
        }
        if (changed) {
            container.setChanged();
        }
        return changed;
    }

    /** The slots of an open menu (a chest, a shulker box...), then sends the changes. */
    public void refresh(HolderLookup.Provider registries, AbstractContainerMenu menu) {
        boolean changed = false;
        for (Slot slot : menu.slots) {
            if (refresh(registries, slot.getItem())) {
                slot.setChanged();
                changed = true;
            }
        }
        if (changed) {
            menu.broadcastChanges();
        }
    }

    public void refresh(ServerPlayer player) {
        HolderLookup.Provider registries = player.level().registryAccess();
        boolean changed = refresh(registries, player.getInventory());
        changed |= refresh(registries, player.getEnderChestInventory());
        // The open menu shows the inventory too: its slots may already be up to date, but not yet sent.
        refresh(registries, player.containerMenu);
        if (changed) {
            player.containerMenu.broadcastChanges();
            if (player.containerMenu != player.inventoryMenu) {
                player.inventoryMenu.broadcastChanges();
            }
        }
    }

    public void refreshOnlinePlayers(MinecraftServer server) {
        server.getPlayerList().getPlayers().forEach(this::refresh);
    }
}
