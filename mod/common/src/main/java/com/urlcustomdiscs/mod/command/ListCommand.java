package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import com.urlcustomdiscs.mod.message.text.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.List;

/** {@code /customdisc list [page]}: clicking a name prefills {@code /customdisc give <name>}. */
public final class ListCommand implements SubCommand {

    private static final int PAGE_SIZE = 10;

    private final CommandContextSupport support;

    public ListCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "list";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.LIST;
    }

    @Override
    public MessageKey description() {
        return MessageKey.LIST_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .executes(ctx -> list(ctx.getSource(), 1))
                .then(Commands.argument("page", ModArguments.integer(1))
                        .executes(ctx -> list(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page"))));
    }

    private int list(CommandSourceStack source, int requestedPage) {
        var messages = support.services().messages();
        List<Disc> all = support.services().discs().all();
        if (all.isEmpty()) {
            messages.send(source, MessageKey.LIST_EMPTY);
            return Command.SINGLE_SUCCESS;
        }

        int pages = (all.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int page = Math.min(requestedPage, pages);
        messages.send(source, MessageKey.LIST_HEADER,
                Placeholder.unparsed("count", String.valueOf(all.size())),
                Placeholder.unparsed("page", String.valueOf(page)),
                Placeholder.unparsed("pages", String.valueOf(pages)));

        int from = (page - 1) * PAGE_SIZE;
        for (Disc disc : all.subList(from, Math.min(from + PAGE_SIZE, all.size()))) {
            String command = "/customdisc give " + CommandContextSupport.quoteIfNeeded(disc.displayName());
            messages.send(source, messages.get(MessageKey.LIST_ENTRY, support.placeholders(disc, source))
                    .withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, messages.get(MessageKey.LIST_HOVER)))));
        }

        if (page < pages) {
            messages.send(source, MessageKey.LIST_NEXT_PAGE, Placeholder.unparsed("page", String.valueOf(page + 1)));
        }
        return Command.SINGLE_SUCCESS;
    }
}
