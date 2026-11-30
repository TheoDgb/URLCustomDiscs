package com.urlcustomdiscs.listener;

import com.urlcustomdiscs.pack.PackDistributor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.slf4j.Logger;

/** Sends the disc pack at join, and explains in the console when a player cannot download it. */
public final class PackListener implements Listener {

    private final PackDistributor distributor;
    private final Logger logger;

    public PackListener(PackDistributor distributor, Logger logger) {
        this.distributor = distributor;
        this.logger = logger;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        distributor.send(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        distributor.forget(event.getPlayer());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        if (!PackDistributor.PACK_ID.equals(event.getID())) {
            return;
        }
        Player player = event.getPlayer();
        switch (event.getStatus()) {
            case FAILED_DOWNLOAD, INVALID_URL -> {
                distributor.forget(player);
                logger.warn("{} could not download the disc resource pack ({}). Check that players can reach "
                        + "the pack URL (shown with debug: true). Self-hosted with http-server: open the HTTP port, "
                        + "or set resource-pack.http-server.public-url.",
                        player.getName(), event.getStatus());
            }
            case FAILED_RELOAD -> {
                distributor.forget(player);
                logger.warn("{} downloaded the disc resource pack but could not load it.", player.getName());
            }
            default -> {
                // ACCEPTED, DECLINED, DOWNLOADED, SUCCESSFULLY_LOADED, DISCARDED: nothing to do.
            }
        }
    }
}
