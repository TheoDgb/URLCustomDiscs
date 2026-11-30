package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.command.argument.DiscArguments;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.DiscPermissions;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.slf4j.Logger;

import java.io.UncheckedIOException;

/**
 * {@code /customdisc rename <disc> <new name...>}: the new name is the rest of the line, no quotes needed.
 * Renaming onto an existing name deletes that other disc, so it also needs the right to delete it.
 */
public final class RenameCommand implements SubCommand {

    private final Messages messages;
    private final DiscService discs;
    private final DiscPermissions permissions;
    private final CommandSupport support;
    private final Logger logger;

    public RenameCommand(Messages messages, DiscService discs, DiscPermissions permissions,
                         CommandSupport support, Logger logger) {
        this.messages = messages;
        this.discs = discs;
        this.permissions = permissions;
        this.support = support;
        this.logger = logger;
    }

    @Override
    public String name() {
        return "rename";
    }

    @Override
    public String permission() {
        return Permissions.RENAME;
    }

    @Override
    public MessageKey description() {
        return MessageKey.RENAME_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(DiscArguments.disc("disc", discs)
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> rename(ctx.getSource().getSender(),
                                        StringArgumentType.getString(ctx, "disc"),
                                        StringArgumentType.getString(ctx, "name")))));
    }

    private int rename(CommandSender sender, String currentName, String newName) {
        Disc disc = support.disc(sender, currentName).orElse(null);
        if (disc == null) {
            return 0;
        }
        if (!permissions.canRename(sender, disc)) {
            support.sendNotOwner(sender, disc);
            return 0;
        }

        Disc target = discs.findByName(newName).filter(other -> !other.id().equals(disc.id())).orElse(null);
        if (target != null && !permissions.canDelete(sender, target)) {
            if (sender.hasPermission(Permissions.DELETE)) {
                support.sendNotOwner(sender, target);
            } else {
                messages.send(sender, MessageKey.ERROR_NO_PERMISSION);
            }
            return 0;
        }

        DiscService.RenameResult result;
        try {
            result = discs.rename(disc, newName);
        } catch (DiscException e) {
            support.sendError(sender, e);
            return 0;
        } catch (UncheckedIOException e) {
            logger.error("Could not rename disc {}", disc.id(), e);
            messages.send(sender, MessageKey.ERROR_STORAGE);
            return 0;
        }

        messages.send(sender, MessageKey.RENAME_SUCCESS,
                DiscPlaceholders.of(result.disc()), Placeholder.unparsed("old", disc.displayName()));
        if (result.overwritten() != null) {
            messages.send(sender, MessageKey.RENAME_OVERWRITTEN);
        }
        return Command.SINGLE_SUCCESS;
    }
}
