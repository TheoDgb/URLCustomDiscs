package com.urlcustomdiscs.listener;

import com.urlcustomdiscs.item.DiscItemRefresher;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Brings disc copies up to date where they show up: in a player's inventory at join,
 * in a container when it is opened, and on the ground when picked up.
 */
public final class DiscCopyListener implements Listener {

    private final Plugin plugin;
    private final DiscItemRefresher refresher;

    public DiscCopyListener(Plugin plugin, DiscItemRefresher refresher) {
        this.plugin = plugin;
        this.refresher = refresher;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                refresher.refresh(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        refresher.refresh(event.getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        Item entity = event.getItem();
        ItemStack updated = refresher.refreshed(entity.getItemStack());
        if (updated != null) {
            entity.setItemStack(updated);
        }
    }
}
