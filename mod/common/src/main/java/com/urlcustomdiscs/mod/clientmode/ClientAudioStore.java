package com.urlcustomdiscs.mod.clientmode;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.urlcustomdiscs.mod.audio.AudioFiles;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Client mode: each disc's audio file, kept as it was uploaded, in config/urlcustomdiscs/client-audio/ under its
 * SHA-256 ({@code <hash>.<ext>}), and data/client-audio.json (disc id → file). Players cache the files under the
 * same hash, so a file they already have is never sent again. Thread-safe.
 */
public final class ClientAudioStore {

    /** One disc's file. */
    public record Entry(String hash, AudioFiles.Format format, long size) {
        public String fileName() {
            return hash + "." + format.extension();
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path directory;
    private final Path indexFile;
    private final Logger logger;
    private final Map<String, Entry> byDisc = new HashMap<>();
    /** Imported, not yet assigned to their disc: kept by {@link #deleteUnused}. */
    private final Set<String> pending = new java.util.HashSet<>();

    public ClientAudioStore(Path directory, Path indexFile, Logger logger) {
        this.directory = directory;
        this.indexFile = indexFile;
        this.logger = logger;
    }

    /** Reads the index; entries whose file is gone are dropped. */
    public synchronized void load() throws IOException {
        Files.createDirectories(directory);
        byDisc.clear();
        if (!Files.isRegularFile(indexFile)) {
            return;
        }
        try {
            JsonObject root = GSON.fromJson(Files.readString(indexFile, StandardCharsets.UTF_8), JsonObject.class);
            if (root == null) {
                return;
            }
            for (String discId : root.keySet()) {
                JsonObject value = root.getAsJsonObject(discId);
                Optional<AudioFiles.Format> format = AudioFiles.Format.fromExtension(value.get("format").getAsString());
                if (format.isEmpty()) {
                    continue;
                }
                Entry entry = new Entry(value.get("hash").getAsString(), format.get(), value.get("size").getAsLong());
                if (Files.isRegularFile(directory.resolve(entry.fileName()))) {
                    byDisc.put(discId, entry);
                } else {
                    logger.warn("Client mode: the audio file of disc {} is missing ({}).", discId, entry.fileName());
                }
            }
        } catch (JsonParseException | IllegalStateException | NullPointerException e) {
            throw new IOException("Unreadable " + indexFile + ": " + e.getMessage(), e);
        }
    }

    /**
     * Copies {@code source} into the store (once per content) and returns its entry. Not yet tied to a disc:
     * see {@link #assign}. Blocking.
     */
    public Entry importFile(Path source, AudioFiles.Format format) throws IOException {
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "import-", ".tmp");
        try {
            MessageDigest digest = sha256();
            try (InputStream in = Files.newInputStream(source);
                 OutputStream out = new DigestOutputStream(Files.newOutputStream(temp), digest)) {
                in.transferTo(out);
            }
            Entry entry = new Entry(HexFormat.of().formatHex(digest.digest()), format, Files.size(temp));
            Path target = directory.resolve(entry.fileName());
            synchronized (this) {
                if (!Files.exists(target)) {
                    move(temp, target);
                }
                pending.add(entry.fileName());
            }
            return entry;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** The disc now plays this file (a new disc, or an overwritten one). */
    public synchronized void assign(String discId, Entry entry) throws IOException {
        pending.remove(entry.fileName());
        Entry previous = byDisc.put(discId, entry);
        save();
        if (previous != null && !previous.equals(entry)) {
            deleteUnused();
        }
    }

    /** An imported file that will not be used (the creation failed). */
    public synchronized void discard(Entry entry) {
        pending.remove(entry.fileName());
        deleteUnused();
    }

    /** The disc was deleted (or overwritten by a rename): its file goes if no other disc uses it. */
    public synchronized void remove(String discId) {
        Entry removed = byDisc.remove(discId);
        if (removed == null) {
            return;
        }
        try {
            save();
        } catch (IOException e) {
            logger.error("Could not save {}: {}", indexFile, e.getMessage());
        }
        deleteUnused();
    }

    public synchronized Optional<Entry> get(String discId) {
        return Optional.ofNullable(byDisc.get(discId));
    }

    public synchronized Optional<Entry> byHash(String hash) {
        return byDisc.values().stream().filter(entry -> entry.hash().equals(hash)).findFirst();
    }

    public Path file(Entry entry) {
        return directory.resolve(entry.fileName());
    }

    /**
     * Deletes the files no disc uses any more (an overwritten disc's old audio, leftovers of a crash). A file
     * being sent right now may fail to delete on Windows: it goes at the next cleanup.
     */
    public synchronized void deleteUnused() {
        Set<String> used = byDisc.values().stream().map(Entry::fileName).collect(Collectors.toSet());
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!used.contains(name) && !pending.contains(name) && !name.endsWith(".tmp")) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException e) {
                        // Still open (being sent): next time.
                    }
                }
            }
        } catch (IOException e) {
            logger.warn("Could not clean {}: {}", directory, e.getMessage());
        }
    }

    private void save() throws IOException {
        JsonObject root = new JsonObject();
        byDisc.forEach((discId, entry) -> {
            JsonObject value = new JsonObject();
            value.addProperty("hash", entry.hash());
            value.addProperty("format", entry.format().extension());
            value.addProperty("size", entry.size());
            root.add(discId, value);
        });
        Files.createDirectories(indexFile.getParent());
        Path temp = indexFile.resolveSibling(indexFile.getFileName() + ".tmp");
        Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
        move(temp, indexFile);
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
