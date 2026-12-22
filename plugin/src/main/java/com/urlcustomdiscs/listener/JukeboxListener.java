package com.urlcustomdiscs.listener;

import com.urlcustomdiscs.item.DiscItemInspector;
import com.urlcustomdiscs.item.DiscItemRefresher;
import com.urlcustomdiscs.jukebox.JukeboxPlaybacks;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import org.bukkit.GameEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Jukebox;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.JukeboxInventory;
import org.bukkit.plugin.Plugin;

/**
 * Minecraft plays our discs by itself; this listener only:
 * <ul>
 *   <li>refuses discs that would play the wrong song (deleted disc, outdated copy, prototype item);</li>
 *   <li>tells {@link JukeboxPlaybacks} when a disc may have started, so it can stop it at the real end;</li>
 *   <li>hands loaded chunks to {@link JukeboxPlaybacks} to stop jukeboxes left playing before a restart.</li>
 * </ul>
 */
public final class JukeboxListener implements Listener {

    private final Plugin plugin;
    private final DiscItemInspector inspector;
    private final DiscItemRefresher refresher;
    private final JukeboxPlaybacks playbacks;
    private final Messages messages;

    public JukeboxListener(Plugin plugin, DiscItemInspector inspector, DiscItemRefresher refresher,
                           JukeboxPlaybacks playbacks, Messages messages) {
        this.plugin = plugin;
        this.inspector = inspector;
        this.refresher = refresher;
        this.playbacks = playbacks;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        boolean wasEmpty = block.getState(false) instanceof Jukebox jukebox && !jukebox.hasRecord();

        if (wasEmpty && event.getHand() != null) {
            ItemStack item = event.getItem();
            DiscItemInspector.Result result = inspector.inspect(item);
            if (result.playsWrongSong()) {
                // Swap the copy for its fixed version (or a neutralized one) instead of inserting it.
                event.setCancelled(true);
                Player player = event.getPlayer();
                player.getInventory().setItem(event.getHand(), refresher.refreshed(item));
                messages.send(player, result.state() == DiscItemInspector.State.WRONG_SLOT
                        ? MessageKey.JUKEBOX_DISC_UPDATED
                        : MessageKey.JUKEBOX_INVALID_DISC);
                return;
            }
        }
        // Vanilla inserts or ejects the disc after this event: look at the result next tick.
        plugin.getServer().getScheduler().runTask(plugin, () -> playbacks.check(block, wasEmpty));
    }

    /** Hoppers and droppers filling or emptying a jukebox. */
    @EventHandler(ignoreCancelled = true)
    public void onMove(InventoryMoveItemEvent event) {
        if (event.getSource() instanceof JukeboxInventory source && source.getLocation() != null) {
            // A hopper below took the disc out: forget the playback.
            Block block = source.getLocation().getBlock();
            plugin.getServer().getScheduler().runTask(plugin, () -> playbacks.check(block, false));
            return;
        }
        if (!(event.getDestination() instanceof JukeboxInventory)) {
            return;
        }
        if (inspector.inspect(event.getItem()).playsWrongSong()) {
            event.setCancelled(true);
            return;
        }
        Location location = event.getDestination().getLocation();
        if (location != null) {
            Block block = location.getBlock();
            plugin.getServer().getScheduler().runTask(plugin, () -> playbacks.check(block, true));
        }
    }

    /**
     * A jukebox started a song, whatever put the disc in: a player, a hopper, a dropper, the
     * container above it (since Minecraft 26.4), or anything a later version adds. Minecraft emits
     * this game event on every start (and every second while the song plays), so no playback is missed.
     *
     * <p>Not ignoreCancelled: cancelling a game event only silences sculk sensors, the song still plays.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJukeboxPlay(GenericGameEvent event) {
        if (!GameEvent.JUKEBOX_PLAY.equals(event.getEvent())) {
            return;
        }
        Block block = event.getLocation().getBlock();
        // Look at the jukebox once the insertion is complete.
        plugin.getServer().getScheduler().runTask(plugin, () -> playbacks.songPlaying(block));
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (event.isNewChunk()) {
            return;
        }
        var chunk = event.getChunk();
        plugin.getServer().getScheduler().runTask(plugin, () -> playbacks.handleLoadedChunk(chunk));
    }
}
