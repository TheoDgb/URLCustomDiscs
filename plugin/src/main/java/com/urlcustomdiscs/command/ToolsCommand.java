package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import com.urlcustomdiscs.task.TaskService;
import com.urlcustomdiscs.tool.Tool;
import com.urlcustomdiscs.tool.ToolManager;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * {@code /customdisc tools check}: version and update status of yt-dlp, FFmpeg and Deno.
 * {@code /customdisc tools update}: installs the available updates.
 * Both contact the download sites, so they run in the background.
 */
public final class ToolsCommand implements SubCommand {

    private final Messages messages;
    private final ToolManager tools;
    private final TaskService tasks;
    private final AtomicBoolean updating = new AtomicBoolean();

    public ToolsCommand(Messages messages, ToolManager tools, TaskService tasks) {
        this.messages = messages;
        this.tools = tools;
        this.tasks = tasks;
    }

    @Override
    public String name() {
        return "tools";
    }

    @Override
    public String permission() {
        return Permissions.TOOLS;
    }

    @Override
    public MessageKey description() {
        return MessageKey.TOOLS_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(Commands.literal("check").executes(ctx -> check(ctx.getSource().getSender())))
                .then(Commands.literal("update").executes(ctx -> update(ctx.getSource().getSender())));
    }

    private int check(CommandSender sender) {
        messages.send(sender, MessageKey.TOOLS_CHECKING);
        tasks.supplyAsync(tools::check).thenAcceptAsync(statuses -> {
            messages.send(sender, MessageKey.TOOLS_HEADER, Placeholder.unparsed("platform", tools.platform().toString()));
            boolean anyUpdate = false;
            for (ToolManager.Status status : statuses) {
                send(sender, status);
                anyUpdate |= Boolean.TRUE.equals(status.updateAvailable());
            }
            if (anyUpdate) {
                messages.send(sender, MessageKey.TOOLS_HINT_UPDATE);
            }
        }, tasks.mainThread());
        return Command.SINGLE_SUCCESS;
    }

    private void send(CommandSender sender, ToolManager.Status status) {
        TagResolver placeholders = TagResolver.resolver(
                Placeholder.unparsed("tool", status.tool().id()),
                Placeholder.unparsed("version", status.version() == null ? "?" : status.version()),
                Placeholder.unparsed("command", status.command() == null ? "-" : status.command()),
                Placeholder.unparsed("problem", status.problem() == null ? "" : status.problem()));
        MessageKey key;
        if (status.problem() != null) {
            key = MessageKey.TOOLS_PROBLEM;
        } else if (!status.managed()) {
            key = MessageKey.TOOLS_MANUAL;
        } else if (status.updateAvailable() == null) {
            key = MessageKey.TOOLS_UNKNOWN;
        } else {
            key = status.updateAvailable() ? MessageKey.TOOLS_UPDATE_AVAILABLE : MessageKey.TOOLS_UP_TO_DATE;
        }
        messages.send(sender, key, placeholders);
    }

    private int update(CommandSender sender) {
        if (tools.isPreparing() || !updating.compareAndSet(false, true)) {
            messages.send(sender, MessageKey.TOOLS_BUSY);
            return 0;
        }
        messages.send(sender, MessageKey.TOOLS_UPDATING);
        tasks.supplyAsync(tools::update)
                .whenCompleteAsync((report, error) -> {
                    updating.set(false);
                    if (error != null || report == null) {
                        messages.send(sender, MessageKey.TOOLS_UPDATE_FAILED,
                                Placeholder.unparsed("tool", "tools"), Placeholder.unparsed("reason", "see the console"));
                        return;
                    }
                    for (Map.Entry<Tool, String> failure : report.failures().entrySet()) {
                        messages.send(sender, MessageKey.TOOLS_UPDATE_FAILED,
                                Placeholder.unparsed("tool", failure.getKey().id()),
                                Placeholder.unparsed("reason", failure.getValue()));
                    }
                    List<Tool> updated = report.updated();
                    if (!updated.isEmpty()) {
                        messages.send(sender, MessageKey.TOOLS_UPDATED, Placeholder.unparsed("tools",
                                updated.stream().map(Tool::id).collect(Collectors.joining(", "))));
                    } else if (report.failures().isEmpty()) {
                        messages.send(sender, MessageKey.TOOLS_NOTHING_TO_UPDATE);
                    }
                }, tasks.mainThread());
        return Command.SINGLE_SUCCESS;
    }
}
