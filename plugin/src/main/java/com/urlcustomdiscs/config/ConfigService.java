package com.urlcustomdiscs.config;

import com.urlcustomdiscs.bedrock.BedrockMode;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.tool.ToolManager;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads config.yml into a {@link PluginConfig}.
 * Call {@link #get()} each time you need a value so reloads are picked up.
 */
public final class ConfigService {

    /** Bump this when config.yml changes in a way that needs a migration. */
    private static final int CURRENT_CONFIG_VERSION = 1;

    private final JavaPlugin plugin;
    private volatile PluginConfig config;

    public ConfigService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        // Creates config.yml, or adds the options a newer version introduced.
        YamlFileUpdater.updateAndLog(plugin, "config.yml");
        plugin.reloadConfig();
        FileConfiguration yaml = plugin.getConfig();

        int fileVersion = yaml.getInt("config-version", 0);
        if (fileVersion < CURRENT_CONFIG_VERSION) {
            // Migration hook: rename or convert old keys here when CURRENT_CONFIG_VERSION is bumped.
            plugin.getSLF4JLogger().warn("config.yml is version {}, expected {}.", fileVersion, CURRENT_CONFIG_VERSION);
        }

        String modeValue = yaml.getString("mode", "api");
        HostingMode mode = HostingMode.fromConfig(modeValue).orElseGet(() -> {
            plugin.getSLF4JLogger().warn("Unknown mode '{}', using api.", modeValue);
            return HostingMode.API;
        });
        if (mode == HostingMode.CLIENT) {
            plugin.getSLF4JLogger().warn("mode: client only exists in the URLCustomDiscs mod (Fabric, NeoForge). Using api.");
            mode = HostingMode.API;
        }
        String apiUrl = yaml.getString("api.url", "https://ucd.theodgb.dev").strip();
        while (apiUrl.endsWith("/")) {
            apiUrl = apiUrl.substring(0, apiUrl.length() - 1);
        }

        this.config = new PluginConfig(
                mode,
                apiUrl,
                yaml.getBoolean("debug", false),
                yaml.getBoolean("ownership.enabled", false),
                yaml.getBoolean("creation.give-to-creator", true),
                tools(yaml),
                resourcePack(yaml),
                new PluginConfig.Bedrock(
                        BedrockMode.fromConfig(yaml.getString("bedrock.enabled", "auto")),
                        yaml.getString("bedrock.export-path", "").strip(),
                        yaml.getBoolean("bedrock.reload-prompt", true)));
    }

    public PluginConfig get() {
        return config;
    }

    private static ToolManager.Settings tools(FileConfiguration yaml) {
        Map<String, String> commands = new HashMap<>();
        for (String executable : List.of("ffmpeg", "ffprobe", "yt-dlp", "deno")) {
            String value = yaml.getString("tools." + executable, ToolManager.AUTO);
            commands.put(executable, value == null || value.isBlank() ? ToolManager.AUTO : value.strip());
        }
        return new ToolManager.Settings(Map.copyOf(commands), yaml.getBoolean("tools.auto-update", true));
    }

    private PluginConfig.ResourcePack resourcePack(FileConfiguration yaml) {
        String hostingValue = yaml.getString("resource-pack.hosting", "http-server");
        PackHosting hosting = PackHosting.fromConfig(hostingValue).orElseGet(() -> {
            plugin.getSLF4JLogger().warn("Unknown resource-pack.hosting '{}', using http-server.", hostingValue);
            return PackHosting.HTTP_SERVER;
        });
        return new PluginConfig.ResourcePack(
                yaml.getBoolean("resource-pack.required", false),
                hosting,
                yaml.getInt("resource-pack.http-server.port", 8085),
                yaml.getString("resource-pack.http-server.public-url", "").strip(),
                yaml.getString("resource-pack.php-upload.url", "").strip(),
                yaml.getString("resource-pack.php-upload.token", ""),
                yaml.getString("resource-pack.php-upload.public-url", "").strip(),
                yaml.getString("resource-pack.copy.path", "").strip(),
                yaml.getString("resource-pack.copy.public-url", "").strip(),
                yaml.getString("resource-pack.export-path", "").strip());
    }
}
