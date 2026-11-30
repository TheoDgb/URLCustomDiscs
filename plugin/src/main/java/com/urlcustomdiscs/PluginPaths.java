package com.urlcustomdiscs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Folders of plugins/URLCustomDiscs/ (see "Arborescence" in the spec).
 *
 * @param root    the plugin folder.
 * @param importDir audio files dropped by the admin for {@code /customdisc create}.
 * @param library final .ogg of every disc, named {@code <id>.ogg}: with data/discs.json, the source of truth.
 * @param javaPack folder of the generated Java resource pack.
 * @param temp    downloads and builds in progress, emptied at startup.
 * @param bin     tools installed by the plugin (self-hosted).
 * @param bedrockPack folder of the generated Bedrock resource pack.
 */
public record PluginPaths(Path root, Path importDir, Path library, Path javaPack, Path temp, Path bin, Path bedrockPack) {

    /** Paths are made absolute: tools are started from temp/, where a relative path would point nowhere. */
    public static PluginPaths of(Path folder) {
        Path root = folder.toAbsolutePath().normalize();
        return new PluginPaths(
                root,
                root.resolve("import"),
                root.resolve("library"),
                root.resolve("pack").resolve("java"),
                root.resolve("temp"),
                root.resolve("bin"),
                root.resolve("pack").resolve("bedrock"));
    }

    public void createDirectories() throws IOException {
        for (Path dir : new Path[]{importDir, library, javaPack, temp, bin, bedrockPack}) {
            Files.createDirectories(dir);
        }
    }

    /** Deletes whatever a crash or a stop left in temp/. */
    public void cleanTemp() throws IOException {
        if (!Files.isDirectory(temp)) {
            return;
        }
        try (Stream<Path> files = Files.walk(temp)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                if (!path.equals(temp)) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}
