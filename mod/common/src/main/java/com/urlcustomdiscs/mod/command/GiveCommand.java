package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.disc.DiscItems;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** {@code /customdisc give <disc> [player]} */
public final class GiveCommand implements SubCommand {

    private final CommandContextSupport support;

    public GiveCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "give";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.GIVE;
    }

    @Override
    public MessageKey description() {
        return MessageKey.GIVE_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(support.discArgument("disc")
                        .executes(ctx -> give(ctx.getSource(), StringArgumentType.getString(ctx, "disc"), null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> give(ctx.getSource(), StringArgumentType.getString(ctx, "disc"),
                                        EntityArgument.getPlayer(ctx, "player")))));
    }

    private int give(CommandSourceStack source, String discName, ServerPlayer target) {
        if (target == null) {
            target = support.player(source).orElse(null);
            if (target == null) {
                return 0;
            }
        }
        Disc disc = support.disc(source, discName).orElse(null);
        if (disc == null) {
            return 0;
        }

        ItemStack item = DiscItems.create(source.getServer().registryAccess(), disc.id(), disc.slot(), disc.displayName());
        // A full inventory drops the disc at the player's feet instead of losing it.
        if (!target.getInventory().add(item)) {
            target.drop(item, false);
        }

        var messages = support.services().messages();
        messages.send(source, MessageKey.GIVE_SUCCESS,
                support.placeholders(disc, source), Placeholder.unparsed("player", target.getPlainTextName()));
        if (target != source.getPlayer()) {
            messages.send(target, MessageKey.GIVE_RECEIVED, support.placeholders(disc, source));
        }
        return Command.SINGLE_SUCCESS;
    }
}
