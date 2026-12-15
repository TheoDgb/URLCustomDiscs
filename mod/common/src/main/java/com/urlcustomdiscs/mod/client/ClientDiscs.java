package com.urlcustomdiscs.mod.client;

import com.urlcustomdiscs.jukebox.SlotKeys;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.audio.AudioFiles;
import com.urlcustomdiscs.mod.network.AudioChunkPayload;
import com.urlcustomdiscs.mod.network.AudioRequestPayload;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.valueproviders.ConstantFloat;
import com.urlcustomdiscs.mod.message.text.Placeholder;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Client mode, on the player's side: the server's disc list, the audio files cached in
 * .minecraft/urlcustomdiscs-cache/ (named by their SHA-256, so the same file is never downloaded twice, even
 * across servers), and the sound and name of each slot for the mixins. Only active while connected to a server in
 * client mode: elsewhere the resource pack plays the discs as usual.
 */
public final class ClientDiscs {

    /** Where our slot sounds point: urlcustomdiscs:client/slot_N, i.e. sounds/client/slot_N.ogg. */
    private static final String SOUND_PREFIX = "client/slot_";
    private static final String STREAM_PATH_PREFIX = "sounds/" + SOUND_PREFIX;
    /** The cache is trimmed to this size at startup, least recently played first. */
    private static final long MAX_CACHE_BYTES = 4L * 1024 * 1024 * 1024;
    /** Biggest file accepted from a server. */
    private static final long MAX_FILE_BYTES = 1024L * 1024 * 1024;

    private record Slot(String name, String hash, AudioFiles.Format format, long size, boolean stereo) {
    }

    /** A file being received. */
    private static final class Download {
        final long size;
        long received;

        Download(long size) {
            this.size = size;
        }
    }

    private static Path cacheDir;
    private static Consumer<CustomPacketPayload> toServer = payload -> { };
    /** File writes, in order, off the game thread. */
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "URLCustomDiscs-cache");
        thread.setDaemon(true);
        return thread;
    });

    /** Read by the sound thread: replaced as a whole. */
    private static volatile Map<Integer, Slot> slots = Map.of();
    private static volatile boolean active;
    /** Changes with every disc list: disc texts already translated are translated again. */
    private static volatile int generation;
    /** "urlcustomdiscs.slot." (disc names and jukebox descriptions). */
    public static final String TRANSLATION_PREFIX = SlotKeys.NAMESPACE + ".slot.";
    /** Game thread only. */
    private static final Map<String, Download> downloads = new HashMap<>();
    private static final Map<Integer, WeighedSoundEvents> soundEvents = new ConcurrentHashMap<>();

    private ClientDiscs() {
    }

    /** Called once by the loader's client entry point. */
    public static void init(Path gameDir, Consumer<CustomPacketPayload> sendToServer) {
        cacheDir = gameDir.resolve("urlcustomdiscs-cache");
        toServer = sendToServer;
        WRITER.execute(ClientDiscs::cleanCache);
    }

    // ---- Server messages (game thread) ----

    public static void onCatalog(DiscCatalogPayload catalog) {
        if (catalog.protocol() != DiscCatalogPayload.PROTOCOL) {
            UrlCustomDiscsMod.LOGGER.warn("This server runs another version of URLCustomDiscs (protocol {}, yours {}): "
                + "update the mod on both sides.", catalog.protocol(), DiscCatalogPayload.PROTOCOL);
        }
        Map<Integer, Slot> next = new HashMap<>();
        List<byte[]> missing = new ArrayList<>();
        Set<String> asked = new HashSet<>();
        long missingBytes = 0;
        for (DiscCatalogPayload.Entry entry : catalog.entries()) {
            var format = AudioFiles.Format.fromExtension(entry.format());
            if (format.isEmpty() || entry.slot() < 0 || entry.slot() >= SlotKeys.SLOT_COUNT
                || entry.size() <= 0 || entry.size() > MAX_FILE_BYTES) {
                continue;
            }
            String hash = HexFormat.of().formatHex(entry.hash());
            next.put(entry.slot(), new Slot(entry.name(), hash, format.get(), entry.size(), entry.stereo()));
            if (!Files.isRegularFile(cached(hash)) && !downloads.containsKey(hash) && asked.add(hash)) {
                missing.add(entry.hash());
                missingBytes += entry.size();
                downloads.put(hash, new Download(entry.size()));
            }
        }
        slots = Map.copyOf(next);
        active = true;
        generation++;
        soundEvents.clear();
        if (!missing.isEmpty()) {
            toServer.accept(new AudioRequestPayload(missing));
            overlay(MessageKey.CLIENT_DOWNLOADING, Placeholder.unparsed("count", String.valueOf(missing.size())),
                Placeholder.unparsed("size", String.valueOf(Math.max(1, Math.round(missingBytes / 1048576.0)))));
        }
    }

    public static void onChunk(AudioChunkPayload chunk) {
        String hash = HexFormat.of().formatHex(chunk.hash());
        Download download = downloads.get(hash);
        if (download == null || chunk.offset() != download.received || chunk.totalSize() != download.size
            || chunk.offset() + chunk.data().length > download.size) {
            return; // not asked for, or out of order: ignored (asked again with the next catalog)
        }
        download.received += chunk.data().length;
        boolean complete = download.received >= download.size;
        if (complete) {
            downloads.remove(hash);
        }
        WRITER.execute(() -> write(hash, chunk.offset(), chunk.data(), complete));
    }

    /** Left the server: the resource pack (if any) plays the discs again. */
    public static void onDisconnect() {
        active = false;
        slots = Map.of();
        generation++;
        soundEvents.clear();
        downloads.clear();
        WRITER.execute(ClientDiscs::deletePartFiles);
    }

    // ---- Cache (writer thread) ----

    private static void write(String hash, long offset, byte[] data, boolean complete) {
        Path part = cacheDir.resolve(hash + ".part");
        try {
            Files.createDirectories(cacheDir);
            try (RandomAccessFile file = new RandomAccessFile(part.toFile(), "rw")) {
                if (offset == 0) {
                    file.setLength(0);
                }
                file.seek(offset);
                file.write(data);
            }
            if (complete) {
                if (!hash.equals(sha256(part))) {
                    Files.deleteIfExists(part);
                    UrlCustomDiscsMod.LOGGER.warn("A disc file from the server was damaged on the way: it will be "
                        + "downloaded again next time.");
                    return;
                }
                move(part, cached(hash));
                Minecraft.getInstance().execute(() -> {
                    if (active && downloads.isEmpty()) {
                        overlay(MessageKey.CLIENT_DOWNLOADED);
                    }
                });
            }
        } catch (IOException e) {
            UrlCustomDiscsMod.LOGGER.error("Could not save a disc file in {}: {}", cacheDir, e.getMessage());
        }
    }

    private static void cleanCache() {
        deletePartFiles();
        if (!Files.isDirectory(cacheDir)) {
            return;
        }
        try (Stream<Path> files = Files.list(cacheDir)) {
            List<Path> all = files.filter(Files::isRegularFile)
                .sorted(Comparator.comparing(ClientDiscs::lastModified).reversed())
                .toList();
            long total = 0;
            for (Path file : all) {
                total += Files.size(file);
                if (total > MAX_CACHE_BYTES) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            UrlCustomDiscsMod.LOGGER.warn("Could not clean {}: {}", cacheDir, e.getMessage());
        }
    }

    private static void deletePartFiles() {
        if (cacheDir == null || !Files.isDirectory(cacheDir)) {
            return;
        }
        try (Stream<Path> files = Files.list(cacheDir)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".part")).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException ignored) {
            // Next time.
        }
    }

    private static FileTime lastModified(Path file) {
        try {
            return Files.getLastModifiedTime(file);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }

    private static Path cached(String hash) {
        return cacheDir.resolve(hash);
    }

    // ---- What the mixins ask ----

    /** The sound event of one of our slots, or null when this server does not use client mode for it. */
    public static WeighedSoundEvents soundEvent(ResourceLocation id) {
        if (!active || !SlotKeys.NAMESPACE.equals(id.getNamespace()) || !id.getPath().startsWith("slot_")) {
            return null;
        }
        int slot = parseSlot(id.getPath().substring("slot_".length()));
        if (slot < 0 || !slots.containsKey(slot)) {
            return null;
        }
        return soundEvents.computeIfAbsent(slot, number -> {
            WeighedSoundEvents event = newSoundEvents(id);
            // Streamed like the vanilla discs, heard up to 16 blocks times the jukebox's volume (64 blocks).
            event.addSound(new Sound(ResourceLocation.fromNamespaceAndPath(SlotKeys.NAMESPACE, SOUND_PREFIX + number),
                ConstantFloat.of(1f), ConstantFloat.of(1f), 1, Sound.Type.FILE, true, false, 16));
            return event;
        });
    }

    /**
     * A sound event with no subtitle. Its constructor changed in 26.4 ((ResourceLocation, String) before,
     * (Component) since): found by reflection so the same code runs on every 26.x version.
     */
    private static WeighedSoundEvents newSoundEvents(ResourceLocation id) {
        try {
            for (java.lang.reflect.Constructor<?> constructor : WeighedSoundEvents.class.getConstructors()) {
                Class<?>[] types = constructor.getParameterTypes();
                if (types.length == 1) {
                    return (WeighedSoundEvents) constructor.newInstance(new Object[]{null});
                }
                if (types.length == 2 && types[0] == ResourceLocation.class) {
                    return (WeighedSoundEvents) constructor.newInstance(id, null);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not create the sound event " + id, e);
        }
        throw new IllegalStateException("No known WeighedSoundEvents constructor in this Minecraft version");
    }

    /** Whether this stream path is one of our slot sounds (urlcustomdiscs:sounds/client/slot_N.ogg). */
    public static boolean isOurStream(ResourceLocation path) {
        return SlotKeys.NAMESPACE.equals(path.getNamespace()) && path.getPath().startsWith(STREAM_PATH_PREFIX);
    }

    /** Opens the slot's cached file (sound thread). A file still downloading plays as silence. */
    public static AudioStream openStream(ResourceLocation path) throws IOException {
        String rest = path.getPath().substring(STREAM_PATH_PREFIX.length());
        int slotNumber = parseSlot(rest.endsWith(".ogg") ? rest.substring(0, rest.length() - 4) : rest);
        Slot slot = slots.get(slotNumber);
        if (slot == null) {
            return DiscAudioStream.silence();
        }
        Path file = cached(slot.hash());
        if (!Files.isRegularFile(file)) {
            Minecraft.getInstance().execute(() -> overlay(MessageKey.CLIENT_DOWNLOADING,
                Placeholder.unparsed("count", String.valueOf(Math.max(1, downloads.size()))),
                Placeholder.unparsed("size", String.valueOf(Math.max(1, Math.round(slot.size() / 1048576.0))))));
            return DiscAudioStream.silence();
        }
        try {
            // Recently played files stay in the cache longest.
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // Not important.
        }
        return DiscAudioStream.open(file, slot.format(), slot.stereo() ? 2 : 1);
    }

    public static int generation() {
        return generation;
    }

    /** The disc name of a slot, for "Now playing" and item names; null when not ours. */
    public static String name(String translationKey) {
        if (!active || !translationKey.startsWith(SlotKeys.NAMESPACE + ".slot.")) {
            return null;
        }
        String rest = translationKey.substring((SlotKeys.NAMESPACE + ".slot.").length());
        if (rest.endsWith(".name")) {
            rest = rest.substring(0, rest.length() - ".name".length());
        }
        Slot slot = slots.get(parseSlot(rest));
        return slot == null ? null : slot.name();
    }

    private static int parseSlot(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void overlay(MessageKey key, com.urlcustomdiscs.mod.message.text.TagResolver... placeholders) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            // 1.21.11: no sendOverlayMessage yet, the action bar is displayClientMessage(..., true).
            minecraft.player.displayClientMessage(UrlCustomDiscsMod.services().messages().getNative(key, placeholders), true);
        }
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
