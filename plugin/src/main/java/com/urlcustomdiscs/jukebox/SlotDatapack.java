package com.urlcustomdiscs.jukebox;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Paper 1.21 to 1.21.5 have no API to register jukebox songs (RegistryEvents.JUKEBOX_SONG came with 1.21.6), but
 * jukebox songs are data since Minecraft 1.21: the slots are declared by a datapack, written into the main world's
 * datapacks folder before the worlds load. Same files as the mod's built-in data (data/urlcustomdiscs/jukebox_song/).
 * Written again at every startup, with the current disc names (what Bedrock players see in Now Playing).
 */
public final class SlotDatapack {

    public static final String FOLDER_NAME = "urlcustomdiscs";

    /** Data pack formats of Minecraft 1.21 (48) to 1.21.5 (71), and a margin for the snapshots in between. */
    private static final int MIN_FORMAT = 48;
    private static final int MAX_FORMAT = 80;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private SlotDatapack() {
    }

    /**
     * The main world folder: {@code level-name} of server.properties ("world" by default), next to the plugins
     * folder. (A world container set in bukkit.yml or on the command line is not supported.)
     */
    public static Path worldFolder(Path serverRoot) throws IOException {
        Properties properties = new Properties();
        Path file = serverRoot.resolve("server.properties");
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        }
        String levelName = properties.getProperty("level-name", "world").trim();
        return serverRoot.resolve(levelName.isEmpty() ? "world" : levelName);
    }

    /** Replaces {@code <world>/datapacks/urlcustomdiscs} with the 512 slots. */
    public static void write(Path worldFolder, Map<Integer, String> namesBySlot) throws IOException {
        Path pack = worldFolder.resolve("datapacks").resolve(FOLDER_NAME);
        deleteRecursively(pack);
        Path songs = pack.resolve("data").resolve(SlotKeys.NAMESPACE).resolve("jukebox_song");
        Files.createDirectories(songs);
        writeJson(pack.resolve("pack.mcmeta"), packMeta());
        for (int slot = 0; slot < SlotKeys.SLOT_COUNT; slot++) {
            String fallback = namesBySlot.getOrDefault(slot, SlotKeys.GENERIC_NAME);
            writeJson(songs.resolve(SlotKeys.path(slot) + ".json"), song(slot, fallback));
        }
    }

    private static JsonObject packMeta() {
        JsonArray formats = new JsonArray();
        formats.add(MIN_FORMAT);
        formats.add(MAX_FORMAT);
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "URLCustomDiscs jukebox song slots (written by the plugin at every startup)");
        pack.addProperty("pack_format", MIN_FORMAT);
        pack.add("supported_formats", formats);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return root;
    }

    /** Same values as the plugin's registration on Paper 1.21.6+ (see JukeboxSlots). */
    private static JsonObject song(int slot, String fallback) {
        JsonObject sound = new JsonObject();
        sound.addProperty("sound_id", SlotKeys.key(slot));
        JsonObject description = new JsonObject();
        description.addProperty("translate", SlotKeys.descriptionKey(slot));
        // The fallback is what Bedrock players see in Now Playing.
        description.addProperty("fallback", SlotKeys.bedrockSafe(fallback));
        JsonObject root = new JsonObject();
        root.add("sound_event", sound);
        root.add("description", description);
        root.addProperty("length_in_seconds", JukeboxSlots.SLOT_LENGTH_SECONDS);
        root.addProperty("comparator_output", 15);
        return root;
    }

    private static void writeJson(Path file, JsonObject json) throws IOException {
        Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
    }

    private static void deleteRecursively(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
