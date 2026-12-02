package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.io.UncheckedIOException;

/**
 * {@code /customdisc rename <disc> <new name...>}: the new name is the rest of the line, no quotes needed.
 * Renaming onto an existing name deletes that other disc, so it also needs the right to delete it.
 */
public final class RenameCommand implements SubCommand {

    private final CommandContextSupport support;

    public RenameCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "rename";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.RENAME;
    }

    @Override
    public MessageKey description() {
        return MessageKey.RENAME_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(support.discArgument("disc")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> rename(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "disc"),
                                        StringArgumentType.getString(ctx, "name")))));
    }

    private int rename(CommandSourceStack source, String currentName, String newName) {
        var services = support.services();
        var permissions = services.permissions();
        Disc disc = support.disc(source, currentName).orElse(null);
        if (disc == null) {
            return 0;
        }
        if (!permissions.canRename(source, disc)) {
            support.sendNotOwner(source, disc);
            return 0;
        }

        Disc target = services.discs().findByName(newName).filter(other -> !other.id().equals(disc.id())).orElse(null);
        if (target != null && !permissions.canDelete(source, target)) {
            if (permissions.has(source, ModPermissions.Action.DELETE)) {
                support.sendNotOwner(source, target);
            } else {
                services.messages().send(source, MessageKey.ERROR_NO_PERMISSION);
            }
            return 0;
        }

        DiscService.RenameResult result;
        try {
            result = services.discs().rename(disc, newName);
        } catch (DiscException e) {
            support.sendError(source, e);
            return 0;
        } catch (UncheckedIOException e) {
            services.logger().error("Could not rename disc {}", disc.id(), e);
            services.messages().send(source, MessageKey.ERROR_STORAGE);
            return 0;
        }

        services.messages().send(source, MessageKey.RENAME_SUCCESS,
                support.placeholders(result.disc(), source), Placeholder.unparsed("old", disc.displayName()));
        if (result.overwritten() != null) {
            services.messages().send(source, MessageKey.RENAME_OVERWRITTEN);
        }
        return Command.SINGLE_SUCCESS;
    }
}
