package com.urlcustomdiscs.tool;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** bin/versions.json: which build of each managed tool is installed, to detect updates. */
public final class ToolVersions {

    /** @param marker see {@link ToolInstaller#latestMarker}; @param installedAt ISO date. */
    public record Entry(String marker, String installedAt) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Type TYPE = new TypeToken<Map<String, Entry>>() { }.getType();

    private final Path file;
    private final Map<String, Entry> entries = new HashMap<>();

    public ToolVersions(Path file) {
        this.file = file;
    }

    public synchronized void load() {
        entries.clear();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Entry> loaded = GSON.fromJson(reader, TYPE);
            if (loaded != null) {
                entries.putAll(loaded);
            }
        } catch (IOException | JsonParseException e) {
            // Unknown versions only mean the next check reinstalls the latest build.
            entries.clear();
        }
    }

    public synchronized Optional<Entry> get(Tool tool) {
        return Optional.ofNullable(entries.get(tool.id()));
    }

    public synchronized void put(Tool tool, Entry entry) throws IOException {
        entries.put(tool.id(), entry);
        Files.createDirectories(file.getParent());
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            GSON.toJson(entries, writer);
        }
    }
}
