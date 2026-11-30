package com.urlcustomdiscs.pack;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import com.urlcustomdiscs.task.TaskService;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;

/**
 * Self-hosted mode: Java clients refuse a server resource pack over 250 MB, and then get no custom disc at all.
 * After each build, warns the console and the online admins (urlcustomdiscs.delete) once the pack gets close.
 * (In API mode, the API refuses packs over the plan's limit, far below that.)
 */
public final class PackSizeWarning implements PackService.BuildListener {

    private static final long MEGABYTE = 1024 * 1024;
    /** The game's limit for a server resource pack. */
    public static final long JAVA_LIMIT_MB = 250;
    /** Warn from 90 % of the limit, while there is still room to react. */
    private static final long WARN_FROM_MB = 225;

    private final Messages messages;
    private final TaskService tasks;
    private final Logger logger;

    public PackSizeWarning(Messages messages, TaskService tasks, Logger logger) {
        this.messages = messages;
        this.tasks = tasks;
        this.logger = logger;
    }

    @Override
    public void onBuilt(PackBuild build) {
        long sizeMb;
        try {
            sizeMb = Math.round(Files.size(build.file()) / (double) MEGABYTE);
        } catch (IOException e) {
            return;
        }
        if (sizeMb < WARN_FROM_MB) {
            return;
        }
        boolean over = sizeMb > JAVA_LIMIT_MB;
        if (over) {
            logger.error("The disc resource pack is {} MB, over the {} MB Java clients accept: they will not load it.",
                    sizeMb, JAVA_LIMIT_MB);
        } else {
            logger.warn("The disc resource pack is {} MB; Java clients refuse packs over {} MB.", sizeMb, JAVA_LIMIT_MB);
        }
        MessageKey key = over ? MessageKey.PACK_SIZE_OVER : MessageKey.PACK_SIZE_WARNING;
        tasks.runSync(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.hasPermission(Permissions.DELETE)) {
                    messages.send(player, key,
                            Placeholder.unparsed("size", String.valueOf(sizeMb)),
                            Placeholder.unparsed("limit", String.valueOf(JAVA_LIMIT_MB)));
                }
            }
        });
    }
}
