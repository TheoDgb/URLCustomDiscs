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
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
     * The main world folder, where Minecraft reads the datapacks of every world and dimension, found as the server
     * does (the server API is not ready yet when this runs):
     * <ul>
     *   <li>world container: {@code --world-container} / {@code --world-dir} / {@code --universe} / {@code -W} on
     *       the command line, else {@code settings.world-container} in bukkit.yml, else the server folder;</li>
     *   <li>world name: {@code --level-name} / {@code --world} / {@code -w} on the command line, else
     *       {@code level-name} in server.properties ({@code --config} / {@code -c} if moved), else "world".</li>
     * </ul>
     *
     * @param serverRoot the server's working folder, where relative paths start
     * @param bukkitWorldContainer {@code settings.world-container} of bukkit.yml, or null
     * @param args the server's command-line arguments
     */
    public static Path worldFolder(Path serverRoot, String bukkitWorldContainer, List<String> args) throws IOException {
        String container = option(args, "--world-container", "--world-dir", "--universe", "-W")
                .orElse(bukkitWorldContainer);
        Path worlds = container == null || container.isBlank() ? serverRoot : serverRoot.resolve(container.trim());

        Optional<String> levelName = option(args, "--level-name", "--world", "-w");
        if (levelName.isEmpty()) {
            Path file = serverRoot.resolve(option(args, "--config", "-c").orElse("server.properties"));
            Properties properties = new Properties();
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    properties.load(reader);
                }
            }
            levelName = Optional.ofNullable(properties.getProperty("level-name"));
        }
        String name = levelName.map(String::trim).filter(n -> !n.isEmpty()).orElse("world");
        return worlds.resolve(name);
    }

    /**
     * The server's arguments among the whole java command line (JVM options first): what follows "-jar <file>", or
     * the main class (the first argument that is neither an option nor the value of a class/module path option).
     */
    public static List<String> serverArgs(List<String> javaArgs) {
        for (int i = 0; i < javaArgs.size(); i++) {
            String arg = javaArgs.get(i);
            if (arg.equals("-jar")) {
                return javaArgs.subList(Math.min(i + 2, javaArgs.size()), javaArgs.size());
            }
            if (List.of("-cp", "-classpath", "--class-path", "-p", "--module-path", "-m", "--module").contains(arg)) {
                i++; // skip the option's value
                continue;
            }
            if (!arg.startsWith("-")) {
                return javaArgs.subList(i + 1, javaArgs.size());
            }
        }
        return List.of();
    }

    /**
     * Value of the first of these options on the command line: "--name value", "--name=value", "-x value" or
     * "-xvalue" (as the server's option parser accepts them).
     */
    public static Optional<String> option(List<String> args, String... names) {
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            for (String name : names) {
                if (arg.equals(name) && i + 1 < args.size()) {
                    return Optional.of(args.get(i + 1));
                }
                if (name.startsWith("--") && arg.startsWith(name + "=")) {
                    return Optional.of(arg.substring(name.length() + 1));
                }
                if (!name.startsWith("--") && arg.startsWith(name) && arg.length() > name.length()) {
                    return Optional.of(arg.substring(name.length()));
                }
            }
        }
        return Optional.empty();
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
