package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.urlcustomdiscs.config.HostingMode;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.ModServices;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.ArrayList;
import java.util.List;

/** The {@code /customdisc} command: builds the tree from the subcommands and renders the help, as in the plugin. */
public final class ModCommands {

    public static final String NAME = "customdisc";

    private ModCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ModServices services) {
        CommandContextSupport support = new CommandContextSupport(services);
        List<SubCommand> subCommands = new ArrayList<>(List.of(
                new CreateCommand(support),
                new ListCommand(support),
                new GiveCommand(support),
                new InfoCommand(support),
                new RenameCommand(support),
                new DeleteCommand(support),
                new ReloadCommand(support)));
        // The tools only exist in self-hosted mode; premium plans only in API mode.
        switch (services.mode()) {
            case SELF_HOSTED -> subCommands.add(new ToolsCommand(support));
            case API -> subCommands.add(new PremiumCommand(support));
            case CLIENT -> {
                // Neither: no tools to install, no hosting to pay for.
            }
        }
        if (services.config().debug()) {
            subCommands.add(new DebugCommand(support));
        }

        var permissions = services.permissions();
        var root = Commands.literal(NAME)
                .requires(source -> permissions.has(source, ModPermissions.Action.USE))
                .executes(context -> sendHelp(context.getSource(), services, subCommands))
                .then(Commands.literal("help")
                        .executes(context -> sendHelp(context.getSource(), services, subCommands)));
        for (SubCommand subCommand : subCommands) {
            root.then(subCommand.build()
                    .requires(source -> permissions.has(source, subCommand.permission())));
        }
        dispatcher.register(root);
    }

    private static int sendHelp(CommandSourceStack source, ModServices services, List<SubCommand> subCommands) {
        var messages = services.messages();
        messages.send(source, MessageKey.HELP_HEADER);
        sendHelpEntry(source, services, "help", MessageKey.COMMAND_HELP_DESCRIPTION);
        for (SubCommand subCommand : subCommands) {
            if (services.permissions().has(source, subCommand.permission())) {
                sendHelpEntry(source, services, subCommand.name(), subCommand.description());
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private static void sendHelpEntry(CommandSourceStack source, ModServices services, String name, MessageKey description) {
        var messages = services.messages();
        messages.send(source, MessageKey.HELP_ENTRY,
                Placeholder.unparsed("command", NAME + " " + name),
                Placeholder.component("description", messages.get(description)));
    }
}
