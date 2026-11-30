package com.urlcustomdiscs.listener;

import com.urlcustomdiscs.config.ConfigService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.slf4j.Logger;

/**
 * Example listener. Dependencies come in through the constructor:
 * no static access to the plugin instance.
 */
public final class PlayerJoinListener implements Listener {

    private final ConfigService config;
    private final Logger logger;

    public PlayerJoinListener(ConfigService config, Logger logger) {
        this.config = config;
        this.logger = logger;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (config.get().debug()) {
            logger.info("{} joined.", event.getPlayer().getName());
        }
    }
}
