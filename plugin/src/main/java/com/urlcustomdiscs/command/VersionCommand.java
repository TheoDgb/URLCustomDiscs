package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

/** {@code /customdisc version} */
public final class VersionCommand implements SubCommand {

    private final Messages messages;
    private final String version;

    public VersionCommand(Messages messages, String version) {
        this.messages = messages;
        this.version = version;
    }

    @Override
    public String name() {
        return "version";
    }

    @Override
    public String permission() {
        return CustomDiscCommand.PERMISSION;
    }

    @Override
    public MessageKey description() {
        return MessageKey.COMMAND_VERSION_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name()).executes(context -> {
            messages.send(context.getSource().getSender(), MessageKey.COMMAND_VERSION_OUTPUT,
                    Placeholder.unparsed("version", version));
            return Command.SINGLE_SUCCESS;
        });
    }
}
