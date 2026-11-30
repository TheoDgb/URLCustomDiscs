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
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;

import java.util.Optional;

/** {@code /customdisc info} (held disc) or {@code /customdisc info <disc>}. */
public final class InfoCommand implements SubCommand {

    private final Messages messages;
    private final DiscService discs;
    private final DiscItemFactory items;
    private final CommandSupport support;

    public InfoCommand(Messages messages, DiscService discs, DiscItemFactory items, CommandSupport support) {
        this.messages = messages;
        this.discs = discs;
        this.items = items;
        this.support = support;
    }

    @Override
    public String name() {
        return "info";
    }

    @Override
    public String permission() {
        return Permissions.INFO;
    }

    @Override
    public MessageKey description() {
        return MessageKey.INFO_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .executes(ctx -> held(ctx.getSource()))
                .then(DiscArguments.disc("disc", discs)
                        .executes(ctx -> named(ctx.getSource(), StringArgumentType.getString(ctx, "disc"))));
    }

    private int held(CommandSourceStack source) {
        Player player = support.player(source).orElse(null);
        if (player == null) {
            return 0;
        }
        Optional<String> id = items.discIdOf(player.getInventory().getItemInMainHand());
        if (id.isEmpty()) {
            messages.send(player, MessageKey.INFO_NOT_A_DISC);
            return 0;
        }
        Optional<Disc> disc = discs.findById(id.get());
        if (disc.isEmpty()) {
            messages.send(player, MessageKey.INFO_UNKNOWN_DISC, Placeholder.unparsed("id", id.get()));
            return 0;
        }
        messages.send(player, MessageKey.INFO_DETAILS, DiscPlaceholders.of(disc.get()));
        return Command.SINGLE_SUCCESS;
    }

    private int named(CommandSourceStack source, String name) {
        var sender = source.getSender();
        return support.disc(sender, name)
                .map(disc -> {
                    messages.send(sender, MessageKey.INFO_DETAILS, DiscPlaceholders.of(disc));
                    return Command.SINGLE_SUCCESS;
                })
                .orElse(0);
    }
}
