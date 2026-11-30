package com.urlcustomdiscs.message;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import com.urlcustomdiscs.config.YamlFileUpdater;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Loads messages.yml and turns entries into Adventure components with MiniMessage.
 * Keys missing from the user's file fall back to the default file shipped in the jar.
 */
public final class Messages {

    private static final String FILE_NAME = "messages.yml";

    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private volatile YamlConfiguration yaml = new YamlConfiguration();

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        YamlFileUpdater.updateAndLog(plugin, FILE_NAME);
        File file = new File(plugin.getDataFolder(), FILE_NAME);

        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        loaded.setDefaults(loadBundledDefaults());
        this.yaml = loaded;
    }

    public Component get(MessageKey key, TagResolver... placeholders) {
        String raw = yaml.getString(key.path());
        if (raw == null) {
            return Component.text(key.path());
        }
        TagResolver prefix = Placeholder.parsed("prefix", yaml.getString(MessageKey.PREFIX.path(), ""));
        return miniMessage.deserialize(raw, TagResolver.resolver(prefix, TagResolver.resolver(placeholders)));
    }

    public void send(Audience audience, MessageKey key, TagResolver... placeholders) {
        audience.sendMessage(get(key, placeholders));
    }

    private YamlConfiguration loadBundledDefaults() {
        try (InputStream stream = plugin.getResource(FILE_NAME)) {
            if (stream == null) {
                return new YamlConfiguration();
            }
            return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Could not read the bundled {}", FILE_NAME, e);
            return new YamlConfiguration();
        }
    }
}
