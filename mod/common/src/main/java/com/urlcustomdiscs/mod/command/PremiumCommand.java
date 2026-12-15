package com.urlcustomdiscs.mod.command;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.message.ModDiscPlaceholders;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.remote.ApiError;
import com.urlcustomdiscs.remote.ApiSync;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import com.urlcustomdiscs.mod.message.text.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.CompletionException;

/**
 * {@code /customdisc premium}, {@code premium link <Ko-fi e-mail>}, {@code premium move <code>}: same as the
 * plugin's PremiumCommand.
 */
public final class PremiumCommand implements SubCommand {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    private final CommandContextSupport support;

    public PremiumCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "premium";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.PREMIUM;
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
                        .then(Commands.argument("email", ModArguments.greedyString()).executes(context -> {
                            link(context.getSource(), StringArgumentType.getString(context, "email"));
                            return Command.SINGLE_SUCCESS;
                        })))
                .then(Commands.literal("move")
                        .then(Commands.argument("code", ModArguments.word()).executes(context -> {
                            move(context.getSource(), StringArgumentType.getString(context, "code"));
                            return Command.SINGLE_SUCCESS;
                        })))
                .executes(context -> {
                    status(context.getSource());
                    return Command.SINGLE_SUCCESS;
                });
    }

    private ApiSync api(CommandSourceStack source) {
        ApiSync api = support.services().api();
        if (api == null) {
            support.services().messages().send(source, MessageKey.PREMIUM_UNREACHABLE, Placeholder.unparsed("reason", "not connected yet"));
        }
        return api;
    }

    private void status(CommandSourceStack source) {
        var services = support.services();
        ApiSync api = api(source);
        if (api == null) {
            return;
        }
        services.messages().send(source, MessageKey.PREMIUM_LOADING);
        api.status().whenCompleteAsync((status, error) -> {
            if (error != null) {
                Throwable cause = unwrap(error);
                services.messages().send(source, MessageKey.PREMIUM_UNREACHABLE,
                        Placeholder.unparsed("reason", cause instanceof ApiError apiError ? apiError.getMessage() : String.valueOf(cause)));
            } else {
                show(source, status);
            }
        }, services.mainThread());
    }

    /** Ko-fi sends no message with a membership payment: the admin links it here with their Ko-fi e-mail. */
    private void link(CommandSourceStack source, String rawEmail) {
        var services = support.services();
        var messages = services.messages();
        ApiSync api = api(source);
        if (api == null) {
            return;
        }
        String email = rawEmail.strip();
        messages.send(source, MessageKey.PREMIUM_LOADING);
        api.linkKofi(email).whenCompleteAsync((status, error) -> {
            if (error == null) {
                JsonElement premium = status.get("premium");
                String until = premium != null && premium.isJsonObject()
                        ? DATE.format(Instant.parse(premium.getAsJsonObject().get("until").getAsString())) : "?";
                messages.send(source, MessageKey.PREMIUM_LINKED,
                        Placeholder.unparsed("plan", status.get("plan").getAsString()),
                        Placeholder.unparsed("until", until));
                return;
            }
            Throwable cause = unwrap(error);
            String apiCode = cause instanceof ApiError apiError ? apiError.code() : "";
            switch (apiCode) {
                case "NO_MEMBERSHIP" -> messages.send(source, MessageKey.PREMIUM_LINK_NONE);
                case "LINK_EXPIRED" -> messages.send(source, MessageKey.PREMIUM_LINK_EXPIRED);
                default -> messages.send(source, MessageKey.PREMIUM_UNREACHABLE,
                        Placeholder.unparsed("reason", cause.getMessage() == null ? String.valueOf(cause) : cause.getMessage()));
            }
        }, services.mainThread());
    }

    private void move(CommandSourceStack source, String rawCode) {
        var services = support.services();
        var messages = services.messages();
        ApiSync api = api(source);
        if (api == null) {
            return;
        }
        String code = rawCode.strip().toUpperCase(Locale.ROOT);
        var codeTag = Placeholder.unparsed("code", code);
        messages.send(source, MessageKey.PREMIUM_LOADING);
        api.movePremium(code).whenCompleteAsync((status, error) -> {
            if (error == null) {
                messages.send(source, MessageKey.PREMIUM_MOVED, codeTag);
                return;
            }
            Throwable cause = unwrap(error);
            String apiCode = cause instanceof ApiError apiError ? apiError.code() : "";
            switch (apiCode) {
                case "NO_MEMBERSHIP" -> messages.send(source, MessageKey.PREMIUM_MOVE_NONE);
                case "SAME_SERVER" -> messages.send(source, MessageKey.PREMIUM_MOVE_SAME);
                case "NOT_FOUND" -> messages.send(source, MessageKey.PREMIUM_MOVE_UNKNOWN, codeTag);
                default -> messages.send(source, MessageKey.PREMIUM_UNREACHABLE,
                        Placeholder.unparsed("reason", cause.getMessage() == null ? String.valueOf(cause) : cause.getMessage()));
            }
        }, services.mainThread());
    }

    private void show(CommandSourceStack source, JsonObject status) {
        var messages = support.services().messages();
        JsonObject limits = status.getAsJsonObject("limits");
        messages.send(source, MessageKey.PREMIUM_STATUS,
                Placeholder.unparsed("plan", status.get("plan").getAsString()),
                Placeholder.unparsed("count", String.valueOf(status.get("discCount").getAsInt())),
                Placeholder.unparsed("max_discs", String.valueOf(limits.get("maxDiscs").getAsInt())),
                Placeholder.unparsed("max_duration", ModDiscPlaceholders.duration(limits.get("maxDurationSeconds").getAsInt())),
                Placeholder.unparsed("max_audio", String.valueOf(limits.get("maxAudioMegabytes").getAsInt())),
                Placeholder.unparsed("max_pack", String.valueOf(limits.get("maxPackMegabytes").getAsInt())));

        JsonElement code = status.get("linkCode");
        JsonElement url = status.get("kofiUrl");
        // No Ko-fi on this API (e.g. your own API without memberships): no code to show.
        boolean kofi = code != null && code.isJsonPrimitive() && url != null && url.isJsonPrimitive() && !url.getAsString().isBlank();
        String codeText = kofi ? code.getAsString() : "";
        var codeTag = Placeholder.unparsed("code", codeText);
        var copyTag = Placeholder.styling("copy_code", style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, codeText))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to copy"))));

        JsonElement premium = status.get("premium");
        if (premium != null && premium.isJsonObject()) {
            Instant until = Instant.parse(premium.getAsJsonObject().get("until").getAsString());
            messages.send(source, MessageKey.PREMIUM_ACTIVE, Placeholder.unparsed("until", DATE.format(until)));
        } else if (kofi) {
            messages.send(source, MessageKey.PREMIUM_OFFER,
                    Placeholder.styling("kofi_link", style -> style
                            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url.getAsString()))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(url.getAsString())))));
        }
        if (kofi) {
            messages.send(source, MessageKey.PREMIUM_CODE, codeTag, copyTag);
        }
    }

    private static Throwable unwrap(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }
}
