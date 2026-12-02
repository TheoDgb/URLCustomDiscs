package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.ModServices;
import com.urlcustomdiscs.mod.message.ModDiscPlaceholders;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.Optional;

/** Helpers shared by the commands, each sending the right error message when it fails (plugin: CommandSupport). */
public final class CommandContextSupport {

    private final ModServices services;

    public CommandContextSupport(ModServices services) {
        this.services = services;
    }

    public ModServices services() {
        return services;
    }

    /** The player running the command, or empty after telling the sender it is players only. */
    public Optional<ServerPlayer> player(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            services.messages().send(source, MessageKey.ERROR_PLAYER_ONLY);
        }
        return Optional.ofNullable(player);
    }

    /** The disc with this name, or empty after telling the sender it does not exist. */
    public Optional<Disc> disc(CommandSourceStack source, String name) {
        Optional<Disc> disc = services.discs().findByName(name);
        if (disc.isEmpty()) {
            services.messages().send(source, MessageKey.DISC_NOT_FOUND, Placeholder.unparsed("name", name));
        }
        return disc;
    }

    public TagResolver placeholders(Disc disc, CommandSourceStack source) {
        return ModDiscPlaceholders.of(disc, source.getServer());
    }

    public void sendError(CommandSourceStack source, DiscException error) {
        MessageKey key = switch (error.reason()) {
            case INVALID_NAME -> MessageKey.ERROR_INVALID_NAME;
            case NO_FREE_SLOT -> MessageKey.ERROR_NO_FREE_SLOT;
        };
        services.messages().send(source, key);
    }

    public void sendNotOwner(CommandSourceStack source, Disc disc) {
        services.messages().send(source, MessageKey.ERROR_NOT_OWNER, Placeholder.unparsed("name", disc.displayName()));
    }

    /**
     * A disc name: one word, or "quoted" when it has spaces or special characters.
     * Suggests existing discs, already quoted when needed.
     */
    public RequiredArgumentBuilder<CommandSourceStack, String> discArgument(String argumentName) {
        return Commands.argument(argumentName, StringArgumentType.string())
                .suggests((context, builder) -> {
                    String typed = builder.getRemaining().replace("\"", "").toLowerCase(Locale.ROOT);
                    for (Disc disc : services.discs().all()) {
                        if (disc.displayName().toLowerCase(Locale.ROOT).startsWith(typed)) {
                            builder.suggest(quoteIfNeeded(disc.displayName()));
                        }
                    }
                    return builder.buildFuture();
                });
    }

    /** "intro" stays intro; "No Surprises" becomes "\"No Surprises\"" so Brigadier reads it as one argument. */
    public static String quoteIfNeeded(String value) {
        boolean plain = !value.isEmpty()
                && value.chars().allMatch(c -> StringReader.isAllowedInUnquotedString((char) c));
        if (plain) {
            return value;
        }
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
