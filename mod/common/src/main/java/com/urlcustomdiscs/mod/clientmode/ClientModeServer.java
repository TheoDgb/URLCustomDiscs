package com.urlcustomdiscs.mod.clientmode;

import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.mod.message.ModMessages;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.AudioRequestPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import com.urlcustomdiscs.mod.network.ModNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client mode, on the server: tells each player which file every disc plays ({@link DiscCatalogPayload}), and
 * sends the files they ask for, a piece at a time on each tick so the game never waits for it. Players without
 * the mod are disconnected (client.require-mod). Server thread only.
 */
public final class ClientModeServer {

    /** A file being sent to one player. */
    private static final class Transfer {
        final String hash;
        final ClientAudioStore.Entry entry;
        FileChannel channel;
        long offset;

        Transfer(String hash, ClientAudioStore.Entry entry) {
            this.hash = hash;
            this.entry = entry;
        }
    }

    /** What one player is waiting for, and how many bytes it may receive now. */
    private static final class PlayerQueue {
        final Deque<Transfer> transfers = new ArrayDeque<>();
        long credit;
    }

    private final DiscService discs;
    private final ClientAudioStore store;
    private final ModNetwork network;
    private final Supplier<ModConfig> config;
    private final ModMessages messages;
    private final Logger logger;
    private final Map<UUID, PlayerQueue> queues = new HashMap<>();

    public ClientModeServer(DiscService discs, ClientAudioStore store, ModNetwork network, Supplier<ModConfig> config,
                            ModMessages messages, Logger logger) {
        this.discs = discs;
        this.store = store;
        this.network = network;
        this.config = config;
        this.messages = messages;
        this.logger = logger;
    }

    /** A player joined: the catalog if it has the mod, otherwise disconnected (unless allowed). */
    public void onJoin(ServerPlayer player) {
        if (!network.hasMod(player)) {
            if (config.get().clientRequireMod()) {
                logger.info("{} does not have the URLCustomDiscs mod: disconnected (client.require-mod).",
                        player.getName().getString());
                player.connection.disconnect(messages.getNative(MessageKey.CLIENT_MOD_REQUIRED));
            }
            return;
        }
        network.send(player, catalog());
    }

    public void onLeave(ServerPlayer player) {
        PlayerQueue queue = queues.remove(player.getUUID());
        if (queue != null) {
            queue.transfers.forEach(ClientModeServer::close);
        }
    }

    /** Discs changed: every player gets the new catalog, and asks for what it lacks. */
    public void broadcastCatalog(MinecraftServer server) {
        DiscCatalogPayload catalog = catalog();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (network.hasMod(player)) {
                network.send(player, catalog);
            }
        }
    }

    public DiscCatalogPayload catalog() {
        List<DiscCatalogPayload.Entry> entries = new ArrayList<>();
        List<Disc> all = new ArrayList<>(discs.all());
        all.sort(Comparator.comparingInt(Disc::slot));
        for (Disc disc : all) {
            if (disc.status() != DiscStatus.READY) {
                continue;
            }
            Optional<ClientAudioStore.Entry> entry = store.get(disc.id());
            if (entry.isEmpty()) {
                continue;
            }
            entries.add(new DiscCatalogPayload.Entry(disc.slot(), disc.displayName(),
                    HexFormat.of().parseHex(entry.get().hash()), entry.get().format().extension(), entry.get().size(),
                    disc.mode() == AudioMode.STEREO));
        }
        return new DiscCatalogPayload(DiscCatalogPayload.PROTOCOL, entries);
    }

    /** The player asks for files: only those of current discs are sent, each once. */
    public void onRequest(ServerPlayer player, AudioRequestPayload request) {
        PlayerQueue queue = queues.computeIfAbsent(player.getUUID(), uuid -> new PlayerQueue());
        for (byte[] rawHash : request.hashes()) {
            String hash = HexFormat.of().formatHex(rawHash);
            boolean queued = queue.transfers.stream().anyMatch(transfer -> transfer.hash.equals(hash));
            Optional<ClientAudioStore.Entry> entry = store.byHash(hash);
            if (!queued && entry.isPresent()) {
                queue.transfers.add(new Transfer(hash, entry.get()));
            }
        }
    }

    /** Each tick: sends the next pieces, within each player's upload speed. */
    public void tick(MinecraftServer server) {
        if (queues.isEmpty()) {
            return;
        }
        // Singleplayer and LAN: the files only cross this computer or the local network.
        long perTick = server.isDedicatedServer()
                ? Math.max(1, config.get().clientUploadSpeedKb()) * 1024L / 20
                : 32L * 1024 * 1024 / 20;
        var iterator = queues.entrySet().iterator();
        while (iterator.hasNext()) {
            var item = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(item.getKey());
            PlayerQueue queue = item.getValue();
            if (player == null || queue.transfers.isEmpty()) {
                queue.transfers.forEach(ClientModeServer::close);
                iterator.remove();
                continue;
            }
            queue.credit = Math.min(queue.credit + perTick, Math.max(perTick, AudioChunkPayload.MAX_DATA) * 2L);
            while (!queue.transfers.isEmpty() && queue.credit >= Math.min(AudioChunkPayload.MAX_DATA, perTick)) {
                Transfer transfer = queue.transfers.peek();
                int sent = sendNext(player, transfer, (int) Math.min(queue.credit, AudioChunkPayload.MAX_DATA));
                if (sent < 0) {
                    close(transfer);
                    queue.transfers.poll();
                    continue;
                }
                queue.credit -= sent;
                if (transfer.offset >= transfer.entry.size()) {
                    close(transfer);
                    queue.transfers.poll();
                }
            }
        }
    }

    /** Bytes sent, or -1 if the file cannot be read any more. */
    private int sendNext(ServerPlayer player, Transfer transfer, int maxBytes) {
        try {
            if (transfer.channel == null) {
                transfer.channel = FileChannel.open(store.file(transfer.entry), StandardOpenOption.READ);
            }
            int length = (int) Math.min(maxBytes, transfer.entry.size() - transfer.offset);
            ByteBuffer buffer = ByteBuffer.allocate(length);
            while (buffer.hasRemaining()) {
                if (transfer.channel.read(buffer, transfer.offset + buffer.position()) < 0) {
                    throw new IOException("file shorter than expected");
                }
            }
            network.send(player, new AudioChunkPayload(HexFormat.of().parseHex(transfer.hash), transfer.entry.size(),
                    transfer.offset, buffer.array()));
            transfer.offset += length;
            return length;
        } catch (IOException e) {
            logger.error("Client mode: could not send {} to {}: {}", transfer.entry.fileName(),
                    player.getName().getString(), e.getMessage());
            return -1;
        }
    }

    private static void close(Transfer transfer) {
        if (transfer.channel != null) {
            try {
                transfer.channel.close();
            } catch (IOException ignored) {
                // Nothing to do.
            }
            transfer.channel = null;
        }
    }
}
