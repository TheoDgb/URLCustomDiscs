package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.command.argument.DiscArguments;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;

import java.util.List;

/** {@code /customdisc list [page]}: clicking a name prefills {@code /customdisc give <name>}. */
public final class ListCommand implements SubCommand {

    private static final int PAGE_SIZE = 10;

    private final Messages messages;
    private final DiscService discs;

    public ListCommand(Messages messages, DiscService discs) {
        this.messages = messages;
        this.discs = discs;
    }

    @Override
    public String name() {
        return "list";
    }

    @Override
    public String permission() {
        return Permissions.LIST;
    }

    @Override
    public MessageKey description() {
        return MessageKey.LIST_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .executes(ctx -> list(ctx.getSource().getSender(), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> list(ctx.getSource().getSender(), IntegerArgumentType.getInteger(ctx, "page"))));
    }

    private int list(CommandSender sender, int requestedPage) {
        List<Disc> all = discs.all();
        if (all.isEmpty()) {
            messages.send(sender, MessageKey.LIST_EMPTY);
            return Command.SINGLE_SUCCESS;
        }

        int pages = (all.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int page = Math.min(requestedPage, pages);
        messages.send(sender, MessageKey.LIST_HEADER,
                Placeholder.unparsed("count", String.valueOf(all.size())),
                Placeholder.unparsed("page", String.valueOf(page)),
                Placeholder.unparsed("pages", String.valueOf(pages)));

        int from = (page - 1) * PAGE_SIZE;
        for (Disc disc : all.subList(from, Math.min(from + PAGE_SIZE, all.size()))) {
            String command = "/customdisc give " + DiscArguments.quoteIfNeeded(disc.displayName());
            sender.sendMessage(messages.get(MessageKey.LIST_ENTRY, DiscPlaceholders.of(disc))
                    .clickEvent(ClickEvent.suggestCommand(command))
                    .hoverEvent(HoverEvent.showText(messages.get(MessageKey.LIST_HOVER))));
        }

        if (page < pages) {
            messages.send(sender, MessageKey.LIST_NEXT_PAGE, Placeholder.unparsed("page", String.valueOf(page + 1)));
        }
        return Command.SINGLE_SUCCESS;
    }
}
