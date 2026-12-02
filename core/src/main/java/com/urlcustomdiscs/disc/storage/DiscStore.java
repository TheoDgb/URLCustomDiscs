package com.urlcustomdiscs.disc.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;

/**
 * Reads and writes data/discs.json. No Bukkit dependency, so the bootstrapper can use it
 * before the server is started.
 */
public final class DiscStore {

    public static final String RELATIVE_PATH = "data/discs.json";

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .registerTypeAdapter(Instant.class, new InstantAdapter().nullSafe())
            .create();

    private final Path file;

    public DiscStore(Path pluginDataDirectory) {
        this.file = pluginDataDirectory.resolve(RELATIVE_PATH);
    }

    public Path file() {
        return file;
    }

    /** Returns an empty store if the file does not exist yet. */
    public StoredDiscs load() throws IOException {
        if (!Files.exists(file)) {
            return StoredDiscs.empty();
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            StoredDiscs data = GSON.fromJson(reader, StoredDiscs.class);
            if (data == null) {
                return StoredDiscs.empty();
            }
            return new StoredDiscs(
                    data.formatVersion(),
                    data.discs() == null ? List.of() : data.discs(),
                    data.everUsedSlots() == null ? List.of() : data.everUsedSlots());
        } catch (JsonParseException e) {
            throw new IOException("Invalid JSON in " + file, e);
        }
    }

    /** Writes to a temporary file then replaces the real one, so a crash never leaves a half-written file. */
    public void save(StoredDiscs data) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
            GSON.toJson(data, writer);
        }
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static final class InstantAdapter extends TypeAdapter<Instant> {
        @Override
        public void write(JsonWriter out, Instant value) throws IOException {
            out.value(value.toString());
        }

        @Override
        public Instant read(JsonReader in) throws IOException {
            return Instant.parse(in.nextString());
        }
    }
}
