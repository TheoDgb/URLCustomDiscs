package com.urlcustomdiscs.command;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.Permissions;
import com.urlcustomdiscs.remote.ApiError;
import com.urlcustomdiscs.remote.ApiSync;
import com.urlcustomdiscs.task.TaskService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.CompletionException;

/**
 * {@code /customdisc premium} (API mode): this server's plan and limits, and when Ko-fi is set up on the API,
 * the Ko-fi link and this server's code.
 * {@code /customdisc premium link <Ko-fi e-mail>}: links a new membership to this server (Ko-fi sends no message
 * with a membership payment, so this is how the API learns which server it is for).
 * {@code /customdisc premium move <code>}: moves this server's membership to the server of the code, without paying again.
 */
public final class PremiumCommand implements SubCommand {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    private final Messages messages;
    private final ApiSync api;
    private final TaskService tasks;

    public PremiumCommand(Messages messages, ApiSync api, TaskService tasks) {
        this.messages = messages;
        this.api = api;
        this.tasks = tasks;
    }

    @Override
    public String name() {
        return "premium";
    }

    @Override
    public String permission() {
        return Permissions.PREMIUM;
    }

    @Override
    public MessageKey description() {
        return MessageKey.COMMAND_PREMIUM_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal(name())
                .then(Commands.literal("link")
                        // greedyString: an e-mail contains "@", which a single word does not accept.
                        .then(Commands.argument("email", StringArgumentType.greedyString()).executes(context -> {
                            link(context.getSource().getSender(), StringArgumentType.getString(context, "email"));
                            return Command.SINGLE_SUCCESS;
                        })))
                .then(Commands.literal("move")
                        .then(Commands.argument("code", StringArgumentType.word()).executes(context -> {
                            move(context.getSource().getSender(), StringArgumentType.getString(context, "code"));
                            return Command.SINGLE_SUCCESS;
                        })))
                .executes(context -> {
            CommandSender sender = context.getSource().getSender();
            messages.send(sender, MessageKey.PREMIUM_LOADING);
            api.status().whenComplete((status, error) -> tasks.runSync(() -> {
                if (error != null) {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                    messages.send(sender, MessageKey.PREMIUM_UNREACHABLE,
                            Placeholder.unparsed("reason", cause instanceof ApiError apiError ? apiError.getMessage() : String.valueOf(cause)));
                } else {
                    show(sender, status);
                }
            }));
            return Command.SINGLE_SUCCESS;
        });
    }

    /** Ko-fi sends no message with a membership payment: the admin links it here with their Ko-fi e-mail. */
    private void link(CommandSender sender, String rawEmail) {
        String email = rawEmail.strip();
        messages.send(sender, MessageKey.PREMIUM_LOADING);
        api.linkKofi(email).whenComplete((status, error) -> tasks.runSync(() -> {
            if (error == null) {
                JsonElement premium = status.get("premium");
                String until = premium != null && premium.isJsonObject()
                        ? DATE.format(Instant.parse(premium.getAsJsonObject().get("until").getAsString())) : "?";
                messages.send(sender, MessageKey.PREMIUM_LINKED,
                        Placeholder.unparsed("plan", status.get("plan").getAsString()),
                        Placeholder.unparsed("until", until));
                return;
            }
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            String apiCode = cause instanceof ApiError apiError ? apiError.code() : "";
            switch (apiCode) {
                case "NO_MEMBERSHIP" -> messages.send(sender, MessageKey.PREMIUM_LINK_NONE);
                case "LINK_EXPIRED" -> messages.send(sender, MessageKey.PREMIUM_LINK_EXPIRED);
                default -> messages.send(sender, MessageKey.PREMIUM_UNREACHABLE,
                        Placeholder.unparsed("reason", cause.getMessage() == null ? String.valueOf(cause) : cause.getMessage()));
            }
        }));
    }

    private void move(CommandSender sender, String rawCode) {
        String code = rawCode.strip().toUpperCase(Locale.ROOT);
        var codeTag = Placeholder.unparsed("code", code);
        messages.send(sender, MessageKey.PREMIUM_LOADING);
        api.movePremium(code).whenComplete((status, error) -> tasks.runSync(() -> {
            if (error == null) {
                messages.send(sender, MessageKey.PREMIUM_MOVED, codeTag);
                return;
            }
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            String apiCode = cause instanceof ApiError apiError ? apiError.code() : "";
            switch (apiCode) {
                case "NO_MEMBERSHIP" -> messages.send(sender, MessageKey.PREMIUM_MOVE_NONE);
                case "SAME_SERVER" -> messages.send(sender, MessageKey.PREMIUM_MOVE_SAME);
                case "NOT_FOUND" -> messages.send(sender, MessageKey.PREMIUM_MOVE_UNKNOWN, codeTag);
                default -> messages.send(sender, MessageKey.PREMIUM_UNREACHABLE,
                        Placeholder.unparsed("reason", cause.getMessage() == null ? String.valueOf(cause) : cause.getMessage()));
            }
        }));
    }

    private void show(CommandSender sender, JsonObject status) {
        JsonObject limits = status.getAsJsonObject("limits");
        messages.send(sender, MessageKey.PREMIUM_STATUS,
                Placeholder.unparsed("plan", status.get("plan").getAsString()),
                Placeholder.unparsed("count", String.valueOf(status.get("discCount").getAsInt())),
                Placeholder.unparsed("max_discs", String.valueOf(limits.get("maxDiscs").getAsInt())),
                Placeholder.unparsed("max_duration", DiscPlaceholders.duration(limits.get("maxDurationSeconds").getAsInt())),
                Placeholder.unparsed("max_audio", String.valueOf(limits.get("maxAudioMegabytes").getAsInt())),
                Placeholder.unparsed("max_pack", String.valueOf(limits.get("maxPackMegabytes").getAsInt())));

        JsonElement code = status.get("linkCode");
        JsonElement url = status.get("kofiUrl");
        // No Ko-fi on this API (e.g. your own API without memberships): no code to show.
        boolean kofi = code != null && code.isJsonPrimitive() && url != null && url.isJsonPrimitive() && !url.getAsString().isBlank();
        String codeText = kofi ? code.getAsString() : "";
        var codeTag = Placeholder.unparsed("code", codeText);
        var copyTag = Placeholder.styling("copy_code", ClickEvent.copyToClipboard(codeText),
                HoverEvent.showText(Component.text("Click to copy")));

        JsonElement premium = status.get("premium");
        if (premium != null && premium.isJsonObject()) {
            Instant until = Instant.parse(premium.getAsJsonObject().get("until").getAsString());
            messages.send(sender, MessageKey.PREMIUM_ACTIVE, Placeholder.unparsed("until", DATE.format(until)));
        } else if (kofi) {
            messages.send(sender, MessageKey.PREMIUM_OFFER,
                    Placeholder.styling("kofi_link", ClickEvent.openUrl(url.getAsString()),
                            HoverEvent.showText(Component.text(url.getAsString()))));
        }
        // The server's code: for /customdisc premium move and to tell the developer which server it is.
        if (kofi) {
            messages.send(sender, MessageKey.PREMIUM_CODE, codeTag, copyTag);
        }
    }
}
