package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.slf4j.Logger;

/** {@code /customdisc reload} */
public final class ReloadCommand implements SubCommand {

    private final Messages messages;
    private final Runnable reloadAction;
    private final Logger logger;

    public ReloadCommand(Messages messages, Runnable reloadAction, Logger logger) {
        this.messages = messages;
        this.reloadAction = reloadAction;
        this.logger = logger;
    }

    @Override
    public String name() {
        return "reload";
    }

    @Override
    public String permission() {
        return Permissions.RELOAD;
    }

    @Override
    public MessageKey description() {
        return MessageKey.COMMAND_RELOAD_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name()).executes(context -> {
            CommandSender sender = context.getSource().getSender();
            try {
                reloadAction.run();
                messages.send(sender, MessageKey.COMMAND_RELOAD_SUCCESS);
            } catch (RuntimeException e) {
                logger.error("Reload failed", e);
                messages.send(sender, MessageKey.COMMAND_RELOAD_FAILURE);
            }
            return Command.SINGLE_SUCCESS;
        });
    }
}
