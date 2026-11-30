package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.command.argument.DiscArguments;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.DiscPermissions;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.slf4j.Logger;

import java.io.UncheckedIOException;

/** {@code /customdisc delete <disc>} */
public final class DeleteCommand implements SubCommand {

    private final Messages messages;
    private final DiscService discs;
    private final DiscPermissions permissions;
    private final CommandSupport support;
    private final Logger logger;

    public DeleteCommand(Messages messages, DiscService discs, DiscPermissions permissions,
                         CommandSupport support, Logger logger) {
        this.messages = messages;
        this.discs = discs;
        this.permissions = permissions;
        this.support = support;
        this.logger = logger;
    }

    @Override
    public String name() {
        return "delete";
    }

    @Override
    public String permission() {
        return Permissions.DELETE;
    }

    @Override
    public MessageKey description() {
        return MessageKey.DELETE_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(DiscArguments.disc("disc", discs)
                        .executes(ctx -> delete(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "disc"))));
    }

    private int delete(CommandSender sender, String name) {
        Disc disc = support.disc(sender, name).orElse(null);
        if (disc == null) {
            return 0;
        }
        if (!permissions.canDelete(sender, disc)) {
            support.sendNotOwner(sender, disc);
            return 0;
        }
        try {
            discs.delete(disc);
        } catch (UncheckedIOException e) {
            logger.error("Could not delete disc {}", disc.id(), e);
            messages.send(sender, MessageKey.ERROR_STORAGE);
            return 0;
        }
        messages.send(sender, MessageKey.DELETE_SUCCESS, DiscPlaceholders.of(disc));
        return Command.SINGLE_SUCCESS;
    }
}
