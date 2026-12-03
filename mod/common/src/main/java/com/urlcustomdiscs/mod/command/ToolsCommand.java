package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.tool.Tool;
import com.urlcustomdiscs.tool.ToolManager;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Self-hosted mode (plugin: ToolsCommand). {@code /customdisc tools check}: version and update status of
 * yt-dlp, FFmpeg and Deno. {@code /customdisc tools update}: installs the available updates.
 * Both contact the download sites, so they run in the background.
 */
public final class ToolsCommand implements SubCommand {

    private final CommandContextSupport support;
    private final AtomicBoolean updating = new AtomicBoolean();

    public ToolsCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "tools";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.TOOLS;
    }

    @Override
    public MessageKey description() {
        return MessageKey.TOOLS_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(Commands.literal("check").executes(context -> check(context.getSource())))
                .then(Commands.literal("update").executes(context -> update(context.getSource())));
    }

    private int check(CommandSourceStack source) {
        var services = support.services();
        var messages = services.messages();
        ToolManager tools = services.tools();
        if (tools == null) {
            messages.send(source, MessageKey.CREATE_TOOLS_INSTALLING);
            return 0;
        }
        messages.send(source, MessageKey.TOOLS_CHECKING);
        services.tasks().supplyAsync(tools::check).thenAcceptAsync(statuses -> {
            messages.send(source, MessageKey.TOOLS_HEADER, Placeholder.unparsed("platform", tools.platform().toString()));
            boolean anyUpdate = false;
            for (ToolManager.Status status : statuses) {
                send(source, status);
                anyUpdate |= Boolean.TRUE.equals(status.updateAvailable());
            }
            if (anyUpdate) {
                messages.send(source, MessageKey.TOOLS_HINT_UPDATE);
            }
        }, services.mainThread());
        return Command.SINGLE_SUCCESS;
    }

    private void send(CommandSourceStack source, ToolManager.Status status) {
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
        support.services().messages().send(source, key, placeholders);
    }

    private int update(CommandSourceStack source) {
        var services = support.services();
        var messages = services.messages();
        ToolManager tools = services.tools();
        if (tools == null || tools.isPreparing() || !updating.compareAndSet(false, true)) {
            messages.send(source, MessageKey.TOOLS_BUSY);
            return 0;
        }
        messages.send(source, MessageKey.TOOLS_UPDATING);
        services.tasks().supplyAsync(tools::update)
                .whenCompleteAsync((report, error) -> {
                    updating.set(false);
                    if (error != null || report == null) {
                        if (error != null) {
                            services.logger().error("Tool update failed", error);
                        }
                        messages.send(source, MessageKey.TOOLS_UPDATE_FAILED,
                                Placeholder.unparsed("tool", "tools"), Placeholder.unparsed("reason", "see the console"));
                        return;
                    }
                    for (Map.Entry<Tool, String> failure : report.failures().entrySet()) {
                        messages.send(source, MessageKey.TOOLS_UPDATE_FAILED,
                                Placeholder.unparsed("tool", failure.getKey().id()),
                                Placeholder.unparsed("reason", failure.getValue()));
                    }
                    List<Tool> updated = report.updated();
                    if (!updated.isEmpty()) {
                        messages.send(source, MessageKey.TOOLS_UPDATED, Placeholder.unparsed("tools",
                                updated.stream().map(Tool::id).collect(Collectors.joining(", "))));
                    } else if (report.failures().isEmpty()) {
                        messages.send(source, MessageKey.TOOLS_NOTHING_TO_UPDATE);
                    }
                }, services.mainThread());
        return Command.SINGLE_SUCCESS;
    }
}
