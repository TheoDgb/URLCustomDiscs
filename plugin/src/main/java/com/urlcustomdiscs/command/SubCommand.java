package com.urlcustomdiscs.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;

/**
 * One {@code /customdisc <name>} subcommand.
 * To add a command: implement this interface and add the instance to the list in
 * {@code URLCustomDiscsPlugin#registerCommands()}. Help and permissions are handled automatically.
 */
public interface SubCommand {

    /** Literal used in game, e.g. "reload". */
    String name();

    /** Permission node required to see and run this subcommand. */
    String permission();

    /** Whether the sender can see and run it. Override when several permissions give access. */
    default boolean canUse(CommandSender sender) {
        return sender.hasPermission(permission());
    }

    /** Message key of the one-line description shown in /customdisc help. */
    MessageKey description();

    /**
     * Brigadier node for this subcommand, starting with {@code Commands.literal(name())}.
     * The permission check is added by {@link CustomDiscCommand}, no need to add it here.
     */
    LiteralArgumentBuilder<CommandSourceStack> build();
}
