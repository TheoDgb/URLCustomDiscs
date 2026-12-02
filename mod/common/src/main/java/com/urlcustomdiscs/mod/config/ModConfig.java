package com.urlcustomdiscs.mod.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * config/urlcustomdiscs/config.yml. A value missing or of the wrong type falls back to the default file shipped
 * in the jar.
 */
public record ModConfig(
        String mode,
        String apiUrl,
        boolean debug,
        boolean ownershipEnabled,
        boolean giveToCreator,
        boolean resourcePackRequired) {

    public static final String FILE_NAME = "config.yml";

    public static ModConfig load(Path file) throws IOException {
        YamlFiles.createIfMissing(file, FILE_NAME);
        Map<String, Object> user = YamlFiles.read(file);
        Map<String, Object> defaults = YamlFiles.readDefault(FILE_NAME);
        Values values = new Values(user, defaults);
        return new ModConfig(
                values.string("mode"),
                stripTrailingSlash(values.string("api.url")),
                values.bool("debug"),
                values.bool("ownership.enabled"),
                values.bool("creation.give-to-creator"),
                values.bool("resource-pack.required"));
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private record Values(Map<String, Object> user, Map<String, Object> defaults) {

        String string(String path) {
            Object value = YamlFiles.get(user, path);
            if (value == null || value instanceof Map<?, ?>) {
                value = YamlFiles.get(defaults, path);
            }
            return value == null ? "" : String.valueOf(value).strip();
        }

        boolean bool(String path) {
            Object value = YamlFiles.get(user, path);
            if (!(value instanceof Boolean)) {
                value = YamlFiles.get(defaults, path);
            }
            return Boolean.TRUE.equals(value);
        }
    }
}
