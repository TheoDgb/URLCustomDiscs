package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.io.UncheckedIOException;

/** {@code /customdisc delete <disc>} */
public final class DeleteCommand implements SubCommand {

    private final CommandContextSupport support;

    public DeleteCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "delete";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.DELETE;
    }

    @Override
    public MessageKey description() {
        return MessageKey.DELETE_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(support.discArgument("disc")
                        .executes(ctx -> delete(ctx.getSource(), StringArgumentType.getString(ctx, "disc"))));
    }

    private int delete(CommandSourceStack source, String name) {
        var services = support.services();
        Disc disc = support.disc(source, name).orElse(null);
        if (disc == null) {
            return 0;
        }
        if (!services.permissions().canDelete(source, disc)) {
            support.sendNotOwner(source, disc);
            return 0;
        }
        try {
            services.discs().delete(disc);
        } catch (UncheckedIOException e) {
            services.logger().error("Could not delete disc {}", disc.id(), e);
            services.messages().send(source, MessageKey.ERROR_STORAGE);
            return 0;
        }
        services.messages().send(source, MessageKey.DELETE_SUCCESS, support.placeholders(disc, source));
        return Command.SINGLE_SUCCESS;
    }
}
