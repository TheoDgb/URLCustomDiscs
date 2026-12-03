package com.urlcustomdiscs.mod.config;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Reading the mod's YAML files (config.yml, messages.yml) with SnakeYAML, and creating them from the defaults. */
public final class YamlFiles {

    private YamlFiles() {
    }

    /** Copies the default file shipped in the jar ({@code /defaults/<name>}) to {@code file} if it does not exist. */
    public static void createIfMissing(Path file, String name) throws IOException {
        if (Files.exists(file)) {
            return;
        }
        Files.createDirectories(file.getParent());
        try (InputStream in = openDefault(name)) {
            Files.copy(in, file);
        }
    }

    public static Map<String, Object> read(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return asMap(yaml().load(reader));
        }
    }

    public static Map<String, Object> readDefault(String name) throws IOException {
        try (InputStream in = openDefault(name)) {
            return asMap(yaml().load(in));
        }
    }

    /** The default file shipped in the jar, as text. */
    public static String readDefaultText(String name) throws IOException {
        try (InputStream in = openDefault(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public static Map<String, Object> parse(String text) {
        return asMap(yaml().load(text));
    }

    /** Value at a dotted path ("api.url"), or null. */
    public static Object get(Map<String, Object> root, String path) {
        Object current = root;
        for (String part : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = map.get(part);
        }
        return current;
    }

    private static InputStream openDefault(String name) throws IOException {
        InputStream in = YamlFiles.class.getResourceAsStream("/defaults/" + name);
        if (in == null) {
            throw new IOException("Default " + name + " missing from the mod jar");
        }
        return in;
    }

    private static Yaml yaml() {
        return new Yaml(new SafeConstructor(new LoaderOptions()));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object loaded) {
        return loaded instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }
}
