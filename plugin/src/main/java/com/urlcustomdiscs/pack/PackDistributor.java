package com.urlcustomdiscs.pack;

import com.urlcustomdiscs.config.ConfigService;
import com.urlcustomdiscs.config.PluginConfig;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Sends the published pack to Java players: at join, and to everyone online after each publish.
 * Always the same pack id, so a new version replaces the previous one without touching the
 * server's other packs. Main thread only.
 */
public final class PackDistributor {

    /** Fixed id of our pack on the client. */
    public static final UUID PACK_ID = UUID.nameUUIDFromBytes("URLCustomDiscs:java-pack".getBytes(StandardCharsets.UTF_8));

    private final ConfigService config;
    private final Messages messages;
    private final Logger logger;
    /** Hash last sent to each online player, so the same pack is never sent twice. */
    private final Map<UUID, String> sent = new HashMap<>();
    private PublishedPack current;
    /** Tells Bedrock players apart. Replaced by Geyser's own check when Geyser runs on this server. */
    private Predicate<UUID> bedrockCheck = PackDistributor::hasFloodgateUuid;

    public PackDistributor(ConfigService config, Messages messages, Logger logger) {
        this.config = config;
        this.messages = messages;
        this.logger = logger;
    }

    /** Called when Geyser runs on this server: it knows its Bedrock players, with or without Floodgate. */
    public void useBedrockCheck(Predicate<UUID> geyserCheck) {
        this.bedrockCheck = uuid -> geyserCheck.test(uuid) || hasFloodgateUuid(uuid);
    }

    public void publish(PublishedPack pack) {
        this.current = pack;
        Bukkit.getOnlinePlayers().forEach(this::send);
    }

    public void send(Player player) {
        if (current == null || current.hosting() == PackHosting.NONE || isBedrock(player)) {
            return;
        }
        if (current.sha1().equals(sent.get(player.getUniqueId()))) {
            return;
        }
        URI uri = urlFor(player, current);
        if (uri == null) {
            return;
        }
        PluginConfig.ResourcePack settings = config.get().resourcePack();
        player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, uri, current.sha1()))
                .required(settings.required())
                .prompt(messages.get(MessageKey.PACK_PROMPT))
                .replace(false)
                .build());
        sent.put(player.getUniqueId(), current.sha1());
        if (config.get().debug()) {
            logger.info("Sent the disc pack to {}: {}", player.getName(), uri);
        }
    }

    /** The player left, or failed to download: the next send must not be skipped. */
    public void forget(Player player) {
        sent.remove(player.getUniqueId());
    }

    /** URL as the player sees it, or null if it cannot be built. */
    public URI urlFor(Player player, PublishedPack pack) {
        String base;
        if (pack.hosting() == PackHosting.HTTP_SERVER) {
            PluginConfig.ResourcePack settings = config.get().resourcePack();
            base = settings.httpPublicUrl().isEmpty()
                    ? "http://" + hostFor(player) + ":" + settings.httpPort() + PackHttpServer.PATH
                    : stripTrailingSlash(settings.httpPublicUrl()) + PackHttpServer.PATH;
        } else {
            base = pack.publicUrl();
        }
        // The hash in the URL defeats web caches that would serve an older pack.
        String url = base + (base.contains("?") ? "&" : "?") + "v=" + pack.sha1();
        try {
            return URI.create(url);
        } catch (IllegalArgumentException e) {
            logger.error("Invalid resource pack URL: {}", url);
            return null;
        }
    }

    /**
     * Bedrock players get the Bedrock pack from Geyser, not this one. Sending them the Java pack could get
     * them kicked when resource-pack.required is true.
     */
    private boolean isBedrock(Player player) {
        return isBedrock(player.getUniqueId());
    }

    /** Also used by the jukebox playbacks. */
    public boolean isBedrock(UUID uuid) {
        return bedrockCheck.test(uuid);
    }

    /**
     * Floodgate gives Bedrock players UUIDs whose first half is zero. The only check available when Geyser
     * runs on a proxy and only Floodgate is on this server.
     */
    private static boolean hasFloodgateUuid(UUID uuid) {
        return uuid.getMostSignificantBits() == 0;
    }

    /** The address the player typed to join: it reaches this machine, so the HTTP server is there too. */
    private static String hostFor(Player player) {
        InetSocketAddress virtualHost = player.getVirtualHost();
        String host = virtualHost != null ? JoinHosts.clean(virtualHost.getHostString()) : null;
        if (host == null || host.isBlank()) {
            host = Bukkit.getIp();
        }
        if (host == null || host.isBlank()) {
            host = "localhost";
        }
        return host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
