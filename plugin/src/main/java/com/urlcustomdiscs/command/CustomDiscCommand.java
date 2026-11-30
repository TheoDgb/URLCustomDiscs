package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;

import java.util.List;

/** Root {@code /customdisc} command: builds the tree from the subcommands and renders the help. */
public final class CustomDiscCommand {

    public static final String NAME = "customdisc";
    public static final String PERMISSION = Permissions.USE;

    private final Messages messages;
    private final List<SubCommand> subCommands;

    public CustomDiscCommand(Messages messages, List<SubCommand> subCommands) {
        this.messages = messages;
        this.subCommands = List.copyOf(subCommands);
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        var root = Commands.literal(NAME)
                .requires(source -> source.getSender().hasPermission(PERMISSION))
                .executes(context -> sendHelp(context.getSource().getSender()))
                .then(Commands.literal("help")
                        .executes(context -> sendHelp(context.getSource().getSender())));

        for (SubCommand subCommand : subCommands) {
            root.then(subCommand.build()
                    .requires(source -> subCommand.canUse(source.getSender())));
        }
        return root.build();
    }

    private int sendHelp(CommandSender sender) {
        messages.send(sender, MessageKey.HELP_HEADER);
        sendHelpEntry(sender, "help", MessageKey.COMMAND_HELP_DESCRIPTION);
        for (SubCommand subCommand : subCommands) {
            if (subCommand.canUse(sender)) {
                sendHelpEntry(sender, subCommand.name(), subCommand.description());
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private void sendHelpEntry(CommandSender sender, String name, MessageKey description) {
        messages.send(sender, MessageKey.HELP_ENTRY,
                Placeholder.unparsed("command", NAME + " " + name),
                Placeholder.component("description", messages.get(description)));
    }
}
