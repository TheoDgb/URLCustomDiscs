package com.urlcustomdiscs.item;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Brings disc copies up to date: new name after a rename, right slot, and neutralized
 * copies of deleted discs. Run wherever copies show up: join, opening a container, pickup,
 * and right after a disc changes.
 */
public final class DiscItemRefresher {

    private final DiscItemFactory items;
    private final DiscItemInspector inspector;
    private final Messages messages;

    public DiscItemRefresher(DiscItemFactory items, DiscItemInspector inspector, Messages messages) {
        this.items = items;
        this.inspector = inspector;
        this.messages = messages;
    }

    /** The up-to-date version of this item, or null when nothing needs to change. */
    public ItemStack refreshed(ItemStack item) {
        DiscItemInspector.Result result = inspector.inspect(item);
        return switch (result.state()) {
            case NOT_OURS -> null;
            case VALID -> result.nameOutdated() ? withAmount(items.create(result.disc()), item) : null;
            case WRONG_SLOT -> withAmount(items.create(result.disc()), item);
            case INVALID -> neutralized(item);
        };
    }

    public ItemStack neutralized(ItemStack item) {
        return items.neutralize(item, messages.get(MessageKey.ITEM_DELETED_NAME));
    }

    public void refresh(Inventory inventory) {
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack updated = refreshed(contents[i]);
            if (updated != null) {
                contents[i] = updated;
                changed = true;
            }
        }
        if (changed) {
            inventory.setContents(contents);
        }
    }

    public void refresh(Player player) {
        refresh(player.getInventory());
        refresh(player.getEnderChest());
        refresh(player.getOpenInventory().getTopInventory());
    }

    public void refreshOnlinePlayers() {
        Bukkit.getOnlinePlayers().forEach(this::refresh);
    }

    private static ItemStack withAmount(ItemStack fresh, ItemStack original) {
        fresh.setAmount(original.getAmount());
        return fresh;
    }
}
