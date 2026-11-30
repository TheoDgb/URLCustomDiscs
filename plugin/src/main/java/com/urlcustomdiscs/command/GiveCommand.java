package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.command.argument.DiscArguments;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.item.DiscItemFactory;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** {@code /customdisc give <disc> [player]} */
public final class GiveCommand implements SubCommand {

    private final Messages messages;
    private final DiscService discs;
    private final DiscItemFactory items;
    private final CommandSupport support;

    public GiveCommand(Messages messages, DiscService discs, DiscItemFactory items, CommandSupport support) {
        this.messages = messages;
        this.discs = discs;
        this.items = items;
        this.support = support;
    }

    @Override
    public String name() {
        return "give";
    }

    @Override
    public String permission() {
        return Permissions.GIVE;
    }

    @Override
    public MessageKey description() {
        return MessageKey.GIVE_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(DiscArguments.disc("disc", discs)
                        .executes(ctx -> give(ctx.getSource(), StringArgumentType.getString(ctx, "disc"), null))
                        .then(Commands.argument("player", ArgumentTypes.player())
                                .executes(ctx -> {
                                    Player target = ctx.getArgument("player", PlayerSelectorArgumentResolver.class)
                                            .resolve(ctx.getSource())
                                            .getFirst();
                                    return give(ctx.getSource(), StringArgumentType.getString(ctx, "disc"), target);
                                })));
    }

    private int give(CommandSourceStack source, String discName, Player target) {
        var sender = source.getSender();
        if (target == null) {
            target = support.player(source).orElse(null);
            if (target == null) {
                return 0;
            }
        }
        Disc disc = support.disc(sender, discName).orElse(null);
        if (disc == null) {
            return 0;
        }

        ItemStack item = items.create(disc);
        Player receiver = target;
        // A full inventory drops the disc at the player's feet instead of losing it.
        receiver.getInventory().addItem(item).values()
                .forEach(leftover -> receiver.getWorld().dropItemNaturally(receiver.getLocation(), leftover));

        messages.send(sender, MessageKey.GIVE_SUCCESS,
                DiscPlaceholders.of(disc), Placeholder.unparsed("player", receiver.getName()));
        if (!receiver.equals(sender)) {
            messages.send(receiver, MessageKey.GIVE_RECEIVED, DiscPlaceholders.of(disc));
        }
        return Command.SINGLE_SUCCESS;
    }
}
