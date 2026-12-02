package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.io.UncheckedIOException;
import java.util.UUID;

/**
 * {@code /customdisc debug create <mono|stereo> <seconds> <name>}: a disc without audio, to test the commands.
 * Only registered when {@code debug: true}.
 */
public final class DebugCommand implements SubCommand {

    private final CommandContextSupport support;

    public DebugCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "debug";
    }

    @Override
    public ModPermissions.Action permission() {
        return ModPermissions.Action.DEBUG;
    }

    @Override
    public MessageKey description() {
        return MessageKey.DEBUG_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        var create = Commands.literal("create");
        for (AudioMode mode : AudioMode.values()) {
            create.then(Commands.literal(mode.id())
                    .then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0))
                            .then(Commands.argument("name", StringArgumentType.greedyString())
                                    .executes(ctx -> create(ctx.getSource(), mode,
                                            DoubleArgumentType.getDouble(ctx, "seconds"),
                                            StringArgumentType.getString(ctx, "name"))))));
        }
        return Commands.literal(name()).then(create);
    }

    private int create(CommandSourceStack source, AudioMode mode, double seconds, String name) {
        var services = support.services();
        Disc existing = services.discs().findByName(name).orElse(null);
        if (existing != null && !services.permissions().canOverwrite(source, existing)) {
            support.sendNotOwner(source, existing);
            return 0;
        }
        UUID creator = source.getPlayer() == null ? null : source.getPlayer().getUUID();
        DiscService.SaveResult result;
        try {
            result = services.discs().createOrReplace(name, mode, seconds, DiscStatus.READY, creator);
        } catch (DiscException e) {
            support.sendError(source, e);
            return 0;
        } catch (UncheckedIOException e) {
            services.logger().error("Could not save disc {}", name, e);
            services.messages().send(source, MessageKey.ERROR_STORAGE);
            return 0;
        }
        services.messages().send(source, result.replaced() ? MessageKey.DEBUG_REPLACED : MessageKey.DEBUG_CREATED,
                support.placeholders(result.disc(), source));
        return Command.SINGLE_SUCCESS;
    }
}
