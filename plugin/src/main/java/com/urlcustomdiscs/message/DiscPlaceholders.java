package com.urlcustomdiscs.message;

import com.urlcustomdiscs.disc.Disc;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * Placeholders describing a disc. Every value is inserted as plain text (unparsed),
 * so a disc named "&lt;red&gt;x" cannot inject formatting into messages.
 */
public final class DiscPlaceholders {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private DiscPlaceholders() {
    }

    public static TagResolver of(Disc disc) {
        return TagResolver.resolver(
                Placeholder.unparsed("name", disc.displayName()),
                Placeholder.unparsed("id", disc.id()),
                Placeholder.unparsed("slot", String.valueOf(disc.slot())),
                Placeholder.unparsed("mode", disc.mode().id()),
                Placeholder.unparsed("duration", duration(disc.durationSeconds())),
                Placeholder.unparsed("status", disc.status().name().toLowerCase(Locale.ROOT)),
                Placeholder.unparsed("creator", creator(disc.creator())),
                Placeholder.unparsed("created", date(disc.createdAt())));
    }

    /** 229.4 → "3:49"; 0 → "?" */
    public static String duration(double seconds) {
        if (seconds <= 0) {
            return "?";
        }
        long total = Math.round(seconds);
        return "%d:%02d".formatted(total / 60, total % 60);
    }

    private static String creator(UUID uuid) {
        if (uuid == null) {
            return "Console";
        }
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name == null ? uuid.toString() : name;
    }

    private static String date(Instant instant) {
        return DATE.format(instant);
    }
}
