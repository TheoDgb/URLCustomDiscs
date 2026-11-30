package com.urlcustomdiscs.command.argument;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;

import java.util.Locale;

/** Brigadier arguments shared by the disc commands. */
public final class DiscArguments {

    private DiscArguments() {
    }

    /**
     * A disc name: one word, or "quoted" when it has spaces or special characters.
     * Suggests existing discs, already quoted when needed.
     */
    public static RequiredArgumentBuilder<CommandSourceStack, String> disc(String argumentName, DiscService discs) {
        return Commands.argument(argumentName, StringArgumentType.string())
                .suggests((context, builder) -> {
                    String typed = builder.getRemaining().replace("\"", "").toLowerCase(Locale.ROOT);
                    for (Disc disc : discs.all()) {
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
