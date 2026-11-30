package com.urlcustomdiscs.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Brings a user's YAML file (config.yml, messages.yml) up to date with the plugin version.
 *
 * <p>{@code saveDefaultConfig()} only copies the bundled file when none exists. Here, at each start:
 * <ul>
 *   <li>options a newer version introduced are added;</li>
 *   <li>options the admin never changed follow the new defaults (a reworded message, a new default address);</li>
 *   <li>options the admin changed are kept as they are;</li>
 *   <li>comments and order come from the bundled file.</li>
 * </ul>
 * "Never changed" is known from {@code .defaults/<name>}: a copy of the bundled file as it was last applied.
 * When something changes, the previous file is kept as {@code <name>.bak}.
 */
public final class YamlFileUpdater {

    private static final String DEFAULTS_FOLDER = ".defaults";

    /** What an update did. */
    public record Result(List<String> added, List<String> updated) {
        public boolean isEmpty() {
            return added.isEmpty() && updated.isEmpty();
        }
    }

    private YamlFileUpdater() {
    }

    /** {@link #update} that logs what it did, or why it could not. Never throws. */
    public static void updateAndLog(JavaPlugin plugin, String fileName) {
        try {
            Result result = update(plugin, fileName);
            if (!result.added().isEmpty()) {
                plugin.getSLF4JLogger().info("{}: added {} new option(s) {}.", fileName, result.added().size(), result.added());
            }
            if (!result.updated().isEmpty()) {
                plugin.getSLF4JLogger().info("{}: {} option(s) you had not changed now have their new default {}.",
                        fileName, result.updated().size(), result.updated());
            }
            if (!result.isEmpty()) {
                plugin.getSLF4JLogger().info("{}: previous file saved as {}.bak.", fileName, fileName);
            }
        } catch (IOException | RuntimeException e) {
            plugin.getSLF4JLogger().warn("Could not update {}: {}. Missing options use their default values.",
                    fileName, e.getMessage());
        }
    }

    /** Creates the file if needed, then adds new options and refreshes unchanged ones. */
    public static Result update(JavaPlugin plugin, String fileName) throws IOException {
        Path file = plugin.getDataFolder().toPath().resolve(fileName);
        Path snapshot = plugin.getDataFolder().toPath().resolve(DEFAULTS_FOLDER).resolve(fileName);
        String bundledText = readBundled(plugin, fileName);
        if (bundledText == null) {
            return new Result(List.of(), List.of());
        }

        if (!Files.exists(file)) {
            plugin.saveResource(fileName, false);
            writeSnapshot(snapshot, bundledText);
            return new Result(List.of(), List.of());
        }

        String previousText = Files.isRegularFile(snapshot) ? Files.readString(snapshot, StandardCharsets.UTF_8) : null;
        if (bundledText.equals(previousText)) {
            return new Result(List.of(), List.of()); // same defaults as last time: nothing new to bring
        }

        YamlConfiguration bundled = parse(bundledText);
        // Without a snapshot (file made before this mechanism), nothing is known to be unchanged: only add.
        YamlConfiguration previous = previousText == null ? null : parse(previousText);
        YamlConfiguration current = YamlConfiguration.loadConfiguration(file.toFile());

        List<String> added = new ArrayList<>();
        List<String> updated = new ArrayList<>();
        for (String path : bundled.getKeys(true)) {
            if (bundled.isConfigurationSection(path)) {
                continue;
            }
            if (!current.contains(path, true)) {
                added.add(path);
            } else if (previous != null && previous.contains(path, true)
                    && Objects.equals(current.get(path), previous.get(path))
                    && !Objects.equals(current.get(path), bundled.get(path))) {
                updated.add(path);
            }
        }

        // The bundled file gives the layout, comments and defaults; the admin's own values are put back in.
        for (String path : current.getKeys(true)) {
            if (!current.isConfigurationSection(path) && !updated.contains(path)) {
                bundled.set(path, current.get(path));
            }
        }
        Files.copy(file, file.resolveSibling(fileName + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        bundled.save(file.toFile());
        writeSnapshot(snapshot, bundledText);
        return new Result(List.copyOf(added), List.copyOf(updated));
    }

    private static YamlConfiguration parse(String text) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (org.bukkit.configuration.InvalidConfigurationException e) {
            throw new IOException("invalid YAML: " + e.getMessage(), e);
        }
        return yaml;
    }

    private static String readBundled(JavaPlugin plugin, String fileName) throws IOException {
        try (InputStream stream = plugin.getResource(fileName)) {
            return stream == null ? null : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void writeSnapshot(Path snapshot, String text) throws IOException {
        Files.createDirectories(snapshot.getParent());
        Files.writeString(snapshot, text, StandardCharsets.UTF_8);
    }
}
