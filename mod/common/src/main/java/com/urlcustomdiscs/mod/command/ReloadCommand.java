package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.io.IOException;

/** {@code /customdisc reload}: re-reads config.yml and messages.yml. */
public final class ReloadCommand implements SubCommand {

    private final CommandContextSupport support;

    public ReloadCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "reload";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.RELOAD;
    }

    @Override
    public MessageKey description() {
        return MessageKey.COMMAND_RELOAD_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name()).executes(context -> {
            var services = support.services();
            try {
                services.reloadFiles();
                services.messages().send(context.getSource(), MessageKey.COMMAND_RELOAD_SUCCESS);
            } catch (IOException | RuntimeException e) {
                services.logger().error("Reload failed", e);
                services.messages().send(context.getSource(), MessageKey.COMMAND_RELOAD_FAILURE);
            }
            return Command.SINGLE_SUCCESS;
        });
    }
}
