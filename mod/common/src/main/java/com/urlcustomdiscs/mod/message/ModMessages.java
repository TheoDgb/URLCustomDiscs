package com.urlcustomdiscs.mod.message;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.config.YamlFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * config/urlcustomdiscs/messages.yml, the same file as the plugin's: MiniMessage entries turned into
 * Minecraft components. Keys missing from the user's file fall back to the default file shipped in the jar.
 */
public final class ModMessages {

    public static final String FILE_NAME = "messages.yml";

    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private volatile Map<String, Object> user = Map.of();
    private volatile Map<String, Object> defaults = Map.of();

    public void load(Path file) throws IOException {
        YamlFiles.createIfMissing(file, FILE_NAME);
        this.defaults = YamlFiles.readDefault(FILE_NAME);
        this.user = YamlFiles.read(file);
    }

    public Component get(MessageKey key, TagResolver... placeholders) {
        String raw = raw(key);
        if (raw == null) {
            return Component.text(key.path());
        }
        TagResolver prefix = Placeholder.parsed("prefix", raw(MessageKey.PREFIX) == null ? "" : raw(MessageKey.PREFIX));
        return miniMessage.deserialize(raw, TagResolver.resolver(prefix, TagResolver.resolver(placeholders)));
    }

    public net.minecraft.network.chat.Component getNative(MessageKey key, TagResolver... placeholders) {
        return NativeComponents.toNative(get(key, placeholders));
    }

    public void send(CommandSourceStack source, MessageKey key, TagResolver... placeholders) {
        source.sendSystemMessage(getNative(key, placeholders));
    }

    public void send(ServerPlayer player, MessageKey key, TagResolver... placeholders) {
        player.sendSystemMessage(getNative(key, placeholders));
    }

    public void send(CommandSourceStack source, Component component) {
        source.sendSystemMessage(NativeComponents.toNative(component));
    }

    private String raw(MessageKey key) {
        Object value = YamlFiles.get(user, key.path());
        if (!(value instanceof String)) {
            value = YamlFiles.get(defaults, key.path());
        }
        return value instanceof String text ? text : null;
    }
}
