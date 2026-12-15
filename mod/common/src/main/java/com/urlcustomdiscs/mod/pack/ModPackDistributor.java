package com.urlcustomdiscs.mod.pack;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.mod.message.ModMessages;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.pack.PackHttpServer;
import com.urlcustomdiscs.pack.PublishedPack;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Sends the published pack to Java players: at join, and to everyone online after each publish (plugin:
 * PackDistributor). Always the same pack id, so a new version replaces the previous one without touching the
 * server's other packs. Server thread only.
 */
public final class ModPackDistributor {

    /** Fixed id of our pack on the client, the same as the plugin's. */
    public static final UUID PACK_ID = UUID.nameUUIDFromBytes("URLCustomDiscs:java-pack".getBytes(StandardCharsets.UTF_8));

    private final Supplier<ModConfig> config;
    private final ModMessages messages;
    private final Logger logger;
    /** Hash last sent to each online player, so the same pack is never sent twice. */
    private final Map<UUID, String> sent = new HashMap<>();
    /** The address each online player typed to join (http-server hosting). */
    private final Map<UUID, String> joinHosts = new HashMap<>();
    private MinecraftServer server;
    private PublishedPack current;
    /** Tells Bedrock players apart. Replaced by Geyser's own check when Geyser runs on this server. */
    private Predicate<UUID> bedrockCheck = ModPackDistributor::hasFloodgateUuid;

    public ModPackDistributor(Supplier<ModConfig> config, ModMessages messages, Logger logger) {
        this.config = config;
        this.messages = messages;
        this.logger = logger;
    }

    /** Geyser runs on this server: it knows its Bedrock players, with or without Floodgate. */
    public void useBedrockCheck(Predicate<UUID> geyserCheck) {
        this.bedrockCheck = uuid -> geyserCheck.test(uuid) || hasFloodgateUuid(uuid);
    }

    public void attach(MinecraftServer server) {
        this.server = server;
    }

    public void detach() {
        this.server = null;
        sent.clear();
        joinHosts.clear();
    }

    public void publish(PublishedPack pack) {
        this.current = pack;
        if (server != null) {
            server.getPlayerList().getPlayers().forEach(this::send);
        }
    }

    public void send(ServerPlayer player) {
        // Taken at the first call after joining, even when there is no pack to send yet.
        String joinHost = joinHosts.computeIfAbsent(player.getUUID(),
                uuid -> JoinAddresses.take(player.connection.getRemoteAddress()));
        if (current == null || current.hosting() == PackHosting.NONE || isBedrock(player)) {
            return;
        }
        if (current.sha1().equals(sent.get(player.getUUID()))) {
            return;
        }
        String base = baseUrl(current, joinHost);
        if (base == null) {
            return;
        }
        // The hash in the URL defeats web caches that would serve an older pack.
        String url = base + (base.contains("?") ? "&" : "?") + "v=" + current.sha1();
        player.connection.send(new ClientboundResourcePackPushPacket(PACK_ID, url, current.sha1(),
                config.get().resourcePackRequired(), Optional.of(messages.getNative(MessageKey.PACK_PROMPT))));
        sent.put(player.getUUID(), current.sha1());
        if (config.get().debug()) {
            logger.info("Sent the disc pack to {}: {}", player.getName().getString(), url);
        }
    }

    /** The player left: the next send must not be skipped. */
    public void forget(ServerPlayer player) {
        sent.remove(player.getUUID());
        joinHosts.remove(player.getUUID());
    }

    /**
     * http-server: the public-url option, or else the address the player typed to join (it reaches this
     * machine, so the HTTP server is there too) with the configured port. Other hostings: their public URL.
     */
    private String baseUrl(PublishedPack pack, String joinHost) {
        if (pack.hosting() != PackHosting.HTTP_SERVER) {
            return pack.publicUrl();
        }
        ModConfig settings = config.get();
        if (!settings.httpPublicUrl().isEmpty()) {
            return settings.httpPublicUrl() + PackHttpServer.PATH;
        }
        String host = joinHost;
        if (host == null || host.isBlank()) {
            host = server == null ? "" : server.getLocalIp();
        }
        if (host == null || host.isBlank()) {
            host = "localhost";
        }
        if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return "http://" + host + ":" + settings.httpPort() + PackHttpServer.PATH;
    }

    /**
     * Bedrock players get the Bedrock pack from Geyser, not this one. Sending them the Java pack could get
     * them kicked when resource-pack.required is true.
     */
    private boolean isBedrock(ServerPlayer player) {
        return bedrockCheck.test(player.getUUID());
    }

    /** Floodgate gives Bedrock players UUIDs whose first half is zero (the only check with Geyser on a proxy). */
    private static boolean hasFloodgateUuid(UUID uuid) {
        return uuid.getMostSignificantBits() == 0;
    }
}
