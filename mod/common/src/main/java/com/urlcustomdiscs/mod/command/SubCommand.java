package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.minecraft.commands.CommandSourceStack;

/** One {@code /customdisc <name>} subcommand, as in the plugin. Help and permission checks are handled by ModCommands. */
public interface SubCommand {

    String name();

    ModPermissions.Action permission();

    MessageKey description();

    LiteralArgumentBuilder<CommandSourceStack> build();
}
