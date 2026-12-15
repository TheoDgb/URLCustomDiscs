package com.urlcustomdiscs.mod.message;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.mod.message.text.Placeholder;
import com.urlcustomdiscs.mod.message.text.TagResolver;
import net.minecraft.server.MinecraftServer;
import com.mojang.authlib.GameProfile;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * Placeholders describing a disc, as in the plugin. Every value is inserted as plain text (unparsed),
 * so a disc named "&lt;red&gt;x" cannot inject formatting into messages.
 */
public final class ModDiscPlaceholders {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private ModDiscPlaceholders() {
    }

    public static TagResolver of(Disc disc, MinecraftServer server) {
        return TagResolver.resolver(
                Placeholder.unparsed("name", disc.displayName()),
                Placeholder.unparsed("id", disc.id()),
                Placeholder.unparsed("slot", String.valueOf(disc.slot())),
                Placeholder.unparsed("mode", disc.mode().id()),
                Placeholder.unparsed("duration", duration(disc.durationSeconds())),
                Placeholder.unparsed("status", disc.status().name().toLowerCase(Locale.ROOT)),
                Placeholder.unparsed("creator", creator(disc.creator(), server)),
                Placeholder.unparsed("created", DATE.format(disc.createdAt())));
    }

    /** 229.4 → "3:49"; 0 → "?" */
    public static String duration(double seconds) {
        if (seconds <= 0) {
            return "?";
        }
        long total = Math.round(seconds);
        return "%d:%02d".formatted(total / 60, total % 60);
    }

    private static String creator(UUID uuid, MinecraftServer server) {
        if (uuid == null) {
            return "Console";
        }
        // Before 1.21.9: the profile cache and GameProfile (NameAndId and nameToIdCache came with 1.21.9).
        var cache = server.getProfileCache();
        return cache == null ? uuid.toString() : cache.get(uuid).map(GameProfile::getName).orElse(uuid.toString());
    }
}
