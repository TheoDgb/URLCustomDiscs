package com.urlcustomdiscs.mod.config;

import com.urlcustomdiscs.bedrock.BedrockMode;
import com.urlcustomdiscs.config.HostingMode;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.pack.PackPublisher;
import com.urlcustomdiscs.tool.ToolManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * config/urlcustomdiscs/config.yml. A value missing or of the wrong type falls back to the default file shipped
 * in the jar.
 *
 * @param mode    null when the value is not "api" or "self-hosted".
 * @param hosting null when the value is not a known hosting method.
 */
public record ModConfig(
        HostingMode mode,
        String rawMode,
        String apiUrl,
        boolean debug,
        boolean ownershipEnabled,
        boolean giveToCreator,
        boolean resourcePackRequired,
        PackHosting hosting,
        String rawHosting,
        int httpPort,
        String httpPublicUrl,
        PackPublisher.Settings publisher,
        BedrockMode bedrockMode,
        String bedrockExportPath,
        boolean bedrockReloadPrompt,
        ToolManager.Settings tools,
        boolean clientRequireMod,
        long clientMaxFileSizeMb,
        long clientUploadSpeedKb) {

    public static final String FILE_NAME = "config.yml";

    public static ModConfig load(Path file) throws IOException {
        YamlFiles.createIfMissing(file, FILE_NAME);
        Map<String, Object> user = YamlFiles.read(file);
        Map<String, Object> defaults = YamlFiles.readDefault(FILE_NAME);
        Values values = new Values(user, defaults);

        Map<String, String> tools = new LinkedHashMap<>();
        for (String executable : List.of("ffmpeg", "ffprobe", "yt-dlp", "deno")) {
            String value = values.string("tools." + executable);
            tools.put(executable, value.isEmpty() ? ToolManager.AUTO : value);
        }
        String rawMode = values.string("mode");
        String rawHosting = values.string("resource-pack.hosting");
        return new ModConfig(
                HostingMode.fromConfig(rawMode).orElse(null),
                rawMode,
                stripTrailingSlash(values.string("api.url")),
                values.bool("debug"),
                values.bool("ownership.enabled"),
                values.bool("creation.give-to-creator"),
                values.bool("resource-pack.required"),
                PackHosting.fromConfig(rawHosting).filter(hosting -> hosting != PackHosting.API).orElse(null),
                rawHosting,
                values.integer("resource-pack.http-server.port"),
                stripTrailingSlash(values.string("resource-pack.http-server.public-url")),
                new PackPublisher.Settings(
                        values.string("resource-pack.export-path"),
                        values.string("resource-pack.copy.path"),
                        values.string("resource-pack.copy.public-url"),
                        values.string("resource-pack.php-upload.url"),
                        values.string("resource-pack.php-upload.public-url"),
                        values.string("resource-pack.php-upload.token")),
                BedrockMode.fromConfig(values.string("bedrock.enabled")),
                values.string("bedrock.export-path"),
                values.bool("bedrock.reload-prompt"),
                new ToolManager.Settings(Map.copyOf(tools), values.bool("tools.auto-update")),
                values.bool("client.require-mod"),
                values.integer("client.max-file-size-mb"),
                values.integer("client.upload-speed-kb"));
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

        int integer(String path) {
            Object value = YamlFiles.get(user, path);
            if (!(value instanceof Number)) {
                value = YamlFiles.get(defaults, path);
            }
            return value instanceof Number number ? number.intValue() : 0;
        }
    }
}
