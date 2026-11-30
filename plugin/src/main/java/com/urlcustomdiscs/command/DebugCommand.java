package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.item.DiscItemFactory;
import com.urlcustomdiscs.jukebox.JukeboxPlaybacks;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.permission.DiscPermissions;
import com.urlcustomdiscs.permission.Permissions;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.block.Block;
import org.bukkit.block.Jukebox;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

import java.io.UncheckedIOException;
import java.util.UUID;
import java.util.function.IntSupplier;

/**
 * Test tools, until real creation exists:
 * <ul>
 *   <li>{@code debug create <mono|stereo> <seconds> <name...>}: a disc without audio, same rules as a real creation</li>
 *   <li>{@code debug jukebox status|stop}: the jukebox you look at</li>
 *   <li>{@code debug bedrock-reload}: sends the Bedrock reload form to every Bedrock player</li>
 * </ul>
 */
public final class DebugCommand implements SubCommand {

    private final Messages messages;
    private final DiscService discs;
    private final DiscItemFactory items;
    private final JukeboxPlaybacks playbacks;
    private final DiscPermissions permissions;
    private final CommandSupport support;
    private final IntSupplier bedrockReload;
    private final Logger logger;

    public DebugCommand(Messages messages, DiscService discs, DiscItemFactory items, JukeboxPlaybacks playbacks,
                        DiscPermissions permissions, CommandSupport support, IntSupplier bedrockReload, Logger logger) {
        this.messages = messages;
        this.discs = discs;
        this.items = items;
        this.playbacks = playbacks;
        this.permissions = permissions;
        this.support = support;
        this.bedrockReload = bedrockReload;
        this.logger = logger;
    }

    @Override
    public String name() {
        return "debug";
    }

    @Override
    public String permission() {
        return Permissions.DEBUG;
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
        return Commands.literal(name())
                .then(create)
                .then(Commands.literal("bedrock-reload").executes(ctx -> {
                    int sent = bedrockReload.getAsInt();
                    messages.send(ctx.getSource().getSender(), sent < 0 ? MessageKey.DEBUG_NO_GEYSER : MessageKey.DEBUG_BEDROCK_RELOAD,
                            Placeholder.unparsed("count", String.valueOf(Math.max(sent, 0))));
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("jukebox")
                        .then(Commands.literal("status").executes(ctx -> jukeboxStatus(ctx.getSource())))
                        .then(Commands.literal("stop").executes(ctx -> jukeboxStop(ctx.getSource()))));
    }

    private int create(CommandSourceStack source, AudioMode mode, double seconds, String name) {
        var sender = source.getSender();
        Disc existing = discs.findByName(name).orElse(null);
        if (existing != null && !permissions.canOverwrite(sender, existing)) {
            support.sendNotOwner(sender, existing);
            return 0;
        }
        UUID creator = source.getExecutor() instanceof Player player ? player.getUniqueId() : null;

        DiscService.SaveResult result;
        try {
            result = discs.createOrReplace(name, mode, seconds, DiscStatus.READY, creator);
        } catch (DiscException e) {
            support.sendError(sender, e);
            return 0;
        } catch (UncheckedIOException e) {
            logger.error("Could not save disc {}", name, e);
            messages.send(sender, MessageKey.ERROR_STORAGE);
            return 0;
        }
        messages.send(sender, result.replaced() ? MessageKey.DEBUG_REPLACED : MessageKey.DEBUG_CREATED,
                DiscPlaceholders.of(result.disc()));
        return Command.SINGLE_SUCCESS;
    }

    private int jukeboxStatus(CommandSourceStack source) {
        Player player = support.player(source).orElse(null);
        Jukebox jukebox = player == null ? null : targetJukebox(player);
        if (jukebox == null) {
            return 0;
        }
        String disc = items.discIdOf(jukebox.getRecord())
                .map(id -> discs.findById(id).map(Disc::displayName).orElse("deleted (" + id + ")"))
                .orElse("-");
        messages.send(player, MessageKey.DEBUG_JUKEBOX_STATUS,
                Placeholder.unparsed("has", String.valueOf(jukebox.hasRecord())),
                Placeholder.unparsed("playing", String.valueOf(jukebox.isPlaying())),
                Placeholder.unparsed("disc", disc),
                Placeholder.unparsed("stop", playbacks.secondsUntilStop(jukebox.getBlock())
                        .stream().mapToObj(seconds -> "%.1f s".formatted(seconds)).findFirst().orElse("-")));
        return Command.SINGLE_SUCCESS;
    }

    private int jukeboxStop(CommandSourceStack source) {
        Player player = support.player(source).orElse(null);
        Jukebox jukebox = player == null ? null : targetJukebox(player);
        if (jukebox == null) {
            return 0;
        }
        jukebox.stopPlaying();
        messages.send(player, MessageKey.DEBUG_JUKEBOX_STOPPED);
        return Command.SINGLE_SUCCESS;
    }

    private Jukebox targetJukebox(Player player) {
        Block block = player.getTargetBlockExact(6);
        // getState(false) = the live block state, so stopPlaying() acts on the real jukebox.
        if (block != null && block.getState(false) instanceof Jukebox jukebox) {
            return jukebox;
        }
        messages.send(player, MessageKey.DEBUG_NO_JUKEBOX);
        return null;
    }
}
