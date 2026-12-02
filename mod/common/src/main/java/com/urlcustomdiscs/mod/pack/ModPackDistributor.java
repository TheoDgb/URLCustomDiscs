package com.urlcustomdiscs.mod.pack;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.mod.message.ModMessages;
import com.urlcustomdiscs.pack.PackHosting;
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
    private MinecraftServer server;
    private PublishedPack current;

    public ModPackDistributor(Supplier<ModConfig> config, ModMessages messages, Logger logger) {
        this.config = config;
        this.messages = messages;
        this.logger = logger;
    }

    public void attach(MinecraftServer server) {
        this.server = server;
    }

    public void detach() {
        this.server = null;
        sent.clear();
    }

    public void publish(PublishedPack pack) {
        this.current = pack;
        if (server != null) {
            server.getPlayerList().getPlayers().forEach(this::send);
        }
    }

    public void send(ServerPlayer player) {
        if (current == null || current.hosting() == PackHosting.NONE || current.publicUrl() == null || isBedrock(player)) {
            return;
        }
        if (current.sha1().equals(sent.get(player.getUUID()))) {
            return;
        }
        // The hash in the URL defeats web caches that would serve an older pack.
        String base = current.publicUrl();
        String url = base + (base.contains("?") ? "&" : "?") + "v=" + current.sha1();
        player.connection.send(new ClientboundResourcePackPushPacket(PACK_ID, url, current.sha1(),
                config.get().resourcePackRequired(), Optional.of(messages.getNative(MessageKey.PACK_PROMPT))));
        sent.put(player.getUUID(), current.sha1());
        if (config.get().debug()) {
            logger.info("Sent the disc pack to {}: {}", player.getPlainTextName(), url);
        }
    }

    /** The player left: the next send must not be skipped. */
    public void forget(ServerPlayer player) {
        sent.remove(player.getUUID());
    }

    /**
     * Bedrock players (Geyser) get the Bedrock pack from Geyser, not this one. Floodgate gives them UUIDs whose
     * first half is zero. (Geyser's own check, which also works without Floodgate, comes with Bedrock support.)
     */
    private static boolean isBedrock(ServerPlayer player) {
        return player.getUUID().getMostSignificantBits() == 0;
    }
}
