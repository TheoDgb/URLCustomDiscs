package com.urlcustomdiscs.mod.message;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.config.YamlFiles;
import com.urlcustomdiscs.mod.message.text.MiniText;
import com.urlcustomdiscs.mod.message.text.Placeholder;
import com.urlcustomdiscs.mod.message.text.TagResolver;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * config/urlcustomdiscs/messages.yml, the same file as the plugin's: MiniMessage entries turned into
 * Minecraft components ({@link MiniText}). Keys missing from the user's file fall back to the default file
 * shipped in the jar.
 */
public final class ModMessages {

    public static final String FILE_NAME = "messages.yml";

    private volatile Map<String, Object> user = Map.of();
    private volatile Map<String, Object> defaults = Map.of();

    public void load(Path file) throws IOException {
        YamlFiles.createIfMissing(file, FILE_NAME);
        this.defaults = YamlFiles.readDefault(FILE_NAME);
        this.user = YamlFiles.read(file);
    }

    public MutableComponent get(MessageKey key, TagResolver... placeholders) {
        String raw = raw(key);
        if (raw == null) {
            return Component.literal(key.path());
        }
        TagResolver prefix = Placeholder.parsed("prefix", raw(MessageKey.PREFIX) == null ? "" : raw(MessageKey.PREFIX));
        return MiniText.parse(raw, TagResolver.resolver(prefix, TagResolver.resolver(placeholders)));
    }

    /** Same as {@link #get} (kept from when messages went through Adventure first). */
    public MutableComponent getNative(MessageKey key, TagResolver... placeholders) {
        return get(key, placeholders);
    }

    public void send(CommandSourceStack source, MessageKey key, TagResolver... placeholders) {
        source.sendSystemMessage(getNative(key, placeholders));
    }

    public void send(ServerPlayer player, MessageKey key, TagResolver... placeholders) {
        player.sendSystemMessage(getNative(key, placeholders));
    }

    public void send(CommandSourceStack source, Component component) {
        source.sendSystemMessage(component);
    }

    private String raw(MessageKey key) {
        Object value = YamlFiles.get(user, key.path());
        if (!(value instanceof String)) {
            value = YamlFiles.get(defaults, key.path());
        }
        return value instanceof String text ? text : null;
    }
}
