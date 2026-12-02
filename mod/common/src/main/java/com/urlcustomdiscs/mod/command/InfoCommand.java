package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.disc.DiscItems;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/** {@code /customdisc info} (held disc) or {@code /customdisc info <disc>}. */
public final class InfoCommand implements SubCommand {

    private final CommandContextSupport support;

    public InfoCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "info";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.INFO;
    }

    @Override
    public MessageKey description() {
        return MessageKey.INFO_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .executes(ctx -> held(ctx.getSource()))
                .then(support.discArgument("disc")
                        .executes(ctx -> named(ctx.getSource(), StringArgumentType.getString(ctx, "disc"))));
    }

    private int held(CommandSourceStack source) {
        ServerPlayer player = support.player(source).orElse(null);
        if (player == null) {
            return 0;
        }
        var messages = support.services().messages();
        Optional<String> id = DiscItems.discIdOf(player.getMainHandItem());
        if (id.isEmpty()) {
            messages.send(source, MessageKey.INFO_NOT_A_DISC);
            return 0;
        }
        Optional<Disc> disc = support.services().discs().findById(id.get());
        if (disc.isEmpty()) {
            messages.send(source, MessageKey.INFO_UNKNOWN_DISC, Placeholder.unparsed("id", id.get()));
            return 0;
        }
        messages.send(source, MessageKey.INFO_DETAILS, support.placeholders(disc.get(), source));
        return Command.SINGLE_SUCCESS;
    }

    private int named(CommandSourceStack source, String name) {
        return support.disc(source, name)
                .map(disc -> {
                    support.services().messages().send(source, MessageKey.INFO_DETAILS, support.placeholders(disc, source));
                    return Command.SINGLE_SUCCESS;
                })
                .orElse(0);
    }
}
