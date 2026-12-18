package com.urlcustomdiscs.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.urlcustomdiscs.audio.AudioConversionException;
import com.urlcustomdiscs.config.ConfigService;
import com.urlcustomdiscs.config.HostingMode;
import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscNames;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.item.DiscItemFactory;
import com.urlcustomdiscs.message.DiscPlaceholders;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.permission.DiscPermissions;
import com.urlcustomdiscs.permission.Permissions;
import com.urlcustomdiscs.remote.ApiError;
import com.urlcustomdiscs.task.TaskService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

/**
 * {@code /customdisc create <mono|stereo> <name> <link or file>}: a http(s) link (direct audio file; also
 * YouTube, SoundCloud... in self-hosted mode) or a file of the import folder. The name is one word or "quoted"; the
 * source is the rest of the line. Recreating an existing name overwrites that disc.
 */
public final class CreateCommand implements SubCommand {

    private static final List<String> AUDIO_EXTENSIONS = List.of(".mp3", ".ogg", ".wav");

    private final Messages messages;
    private final ConfigService config;
    private final DiscService discs;
    private final DiscCreator creation;
    private final DiscItemFactory items;
    private final DiscPermissions permissions;
    private final CommandSupport support;
    private final TaskService tasks;
    private final Path importDir;
    private final Logger logger;

    public CreateCommand(Messages messages, ConfigService config, DiscService discs, DiscCreator creation,
                         DiscItemFactory items, DiscPermissions permissions, CommandSupport support, TaskService tasks,
                         Path importDir, Logger logger) {
        this.messages = messages;
        this.config = config;
        this.discs = discs;
        this.creation = creation;
        this.items = items;
        this.permissions = permissions;
        this.support = support;
        this.tasks = tasks;
        this.importDir = importDir.toAbsolutePath().normalize();
        this.logger = logger;
    }

    @Override
    public String name() {
        return "create";
    }

    @Override
    public String permission() {
        return Permissions.CREATE_FILE;
    }

    @Override
    public boolean canUse(CommandSender sender) {
        return sender.hasPermission(Permissions.CREATE_URL) || sender.hasPermission(Permissions.CREATE_FILE);
    }

    @Override
    public MessageKey description() {
        return MessageKey.CREATE_DESCRIPTION;
    }

    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        var root = Commands.literal(name());
        for (AudioMode mode : AudioMode.values()) {
            root.then(Commands.literal(mode.id())
                    // Only the modes the player may use are offered (create.mono / create.stereo).
                    .requires(source -> source.getSender().hasPermission(Permissions.create(mode)))
                    .then(Commands.argument("name", StringArgumentType.string())
                            .then(Commands.argument("source", StringArgumentType.greedyString())
                                    .suggests((context, builder) -> suggestImportFiles(builder))
                                    .executes(ctx -> create(ctx.getSource(), mode,
                                            StringArgumentType.getString(ctx, "name"),
                                            StringArgumentType.getString(ctx, "source"))))));
        }
        return root;
    }

    private int create(CommandSourceStack source, AudioMode mode, String rawName, String rawSource) {
        CommandSender sender = source.getSender();
        String sourceText = rawSource.strip();
        boolean isUrl = sourceText.regionMatches(true, 0, "http://", 0, 7)
                || sourceText.regionMatches(true, 0, "https://", 0, 8);

        if (!sender.hasPermission(isUrl ? Permissions.CREATE_URL : Permissions.CREATE_FILE)) {
            messages.send(sender, MessageKey.ERROR_NO_PERMISSION);
            return 0;
        }
        if (!sender.hasPermission(Permissions.create(mode))) {
            messages.send(sender, MessageKey.ERROR_NO_PERMISSION_MODE, Placeholder.unparsed("mode", mode.id()));
            return 0;
        }
        Optional<String> name = DiscNames.clean(rawName);
        if (name.isEmpty()) {
            messages.send(sender, MessageKey.ERROR_INVALID_NAME);
            return 0;
        }
        Optional<Disc> existing = discs.findByName(name.get());
        if (existing.isPresent() && !permissions.canOverwrite(sender, existing.get())) {
            if (permissions.ownsOrBypasses(sender, existing.get())) {
                messages.send(sender, MessageKey.ERROR_NO_PERMISSION);
            } else {
                support.sendNotOwner(sender, existing.get());
            }
            return 0;
        }
        Optional<MessageKey> unavailable = creation.unavailable();
        if (unavailable.isPresent()) {
            messages.send(sender, unavailable.get());
            return 0;
        }

        Player player = source.getExecutor() instanceof Player p ? p : null;
        UUID creator = player == null ? null : player.getUniqueId();
        IntConsumer onQueued = position -> tasks.runSync(() ->
                messages.send(sender, MessageKey.CREATE_QUEUED, Placeholder.unparsed("position", String.valueOf(position))));
        CompletableFuture<DiscCreator.CreationResult> creationFuture;

        if (isUrl) {
            Optional<URI> url = parseUrl(sourceText);
            if (url.isEmpty()) {
                messages.send(sender, MessageKey.CREATE_INVALID_URL);
                return 0;
            }
            Optional<MessageKey> refused = creation.refuseUrl(url.get());
            if (refused.isPresent()) {
                messages.send(sender, refused.get());
                return 0;
            }
            messages.send(sender, MessageKey.CREATE_DOWNLOADING, Placeholder.unparsed("name", name.get()));
            creationFuture = creation.createFromUrl(name.get(), mode, url.get(), creator, onQueued);
        } else {
            if (!isAudioFile(sourceText)) {
                messages.send(sender, MessageKey.CREATE_UNSUPPORTED_FORMAT);
                return 0;
            }
            Optional<Path> file = importFile(sourceText);
            if (file.isEmpty()) {
                messages.send(sender, MessageKey.CREATE_FILE_NOT_FOUND, Placeholder.unparsed("file", sourceText));
                return 0;
            }
            messages.send(sender, MessageKey.CREATE_STARTED,
                    Placeholder.unparsed("name", name.get()), Placeholder.unparsed("file", sourceText));
            creationFuture = creation.createFromFile(name.get(), mode, file.get(), creator, onQueued);
        }

        creationFuture.whenCompleteAsync((result, error) -> {
            if (error != null) {
                reportFailure(sender, name.get(), error);
            } else {
                reportSuccess(sender, player, result);
            }
        }, tasks.mainThread());
        return Command.SINGLE_SUCCESS;
    }

    private static Optional<URI> parseUrl(String text) {
        try {
            URI uri = new URI(text);
            boolean http = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            return http && uri.getHost() != null ? Optional.of(uri) : Optional.empty();
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    private void reportSuccess(CommandSender sender, Player player, DiscCreator.CreationResult result) {
        Disc disc = result.disc();
        messages.send(sender, result.replaced() ? MessageKey.CREATE_REPLACED : MessageKey.CREATE_CREATED,
                DiscPlaceholders.of(disc));
        if (!result.replaced() && config.get().giveToCreator() && player != null && player.isOnline()) {
            player.getInventory().addItem(items.create(disc)).values()
                    .forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
            messages.send(player, MessageKey.CREATE_GIVEN);
        }
        // Otherwise players receive the new pack automatically.
        if (config.get().mode() == HostingMode.SELF_HOSTED && config.get().resourcePack().hosting() == PackHosting.NONE) {
            messages.send(sender, MessageKey.CREATE_PACK_READY,
                    Placeholder.unparsed("count", String.valueOf(result.packDiscCount())));
        }
    }

    private void reportFailure(CommandSender sender, String name, Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        switch (cause) {
            case AudioConversionException conversion when conversion.reason() == AudioConversionException.Reason.TOOL_NOT_FOUND ->
                    messages.send(sender, MessageKey.CREATE_TOOL_MISSING, Placeholder.unparsed("tool", conversion.getMessage()));
            case AudioConversionException conversion -> {
                logger.warn("Conversion failed for {}: {}", name, conversion.getMessage());
                messages.send(sender, MessageKey.CREATE_FAILED,
                        Placeholder.unparsed("name", name), Placeholder.unparsed("reason", conversion.getMessage()));
            }
            case DiscException disc -> support.sendError(sender, disc);
            case ApiError api -> reportApiError(sender, name, api);
            default -> {
                logger.error("Could not create disc {}", name, cause);
                messages.send(sender, MessageKey.CREATE_FAILED,
                        Placeholder.unparsed("name", name), Placeholder.unparsed("reason", "see the console"));
            }
        }
    }

    private void reportApiError(CommandSender sender, String name, ApiError error) {
        var nameTag = Placeholder.unparsed("name", name);
        var reasonTag = Placeholder.unparsed("reason", error.getMessage());
        switch (error.code()) {
            case ApiError.UNREACHABLE -> {
                logger.warn("Could not reach the URLCustomDiscs API: {}", error.getMessage());
                messages.send(sender, MessageKey.API_UNREACHABLE, nameTag);
            }
            case "DISC_LIMIT" -> messages.send(sender, MessageKey.API_DISC_LIMIT, nameTag,
                    Placeholder.unparsed("max", String.valueOf(error.detail("maxDiscs"))));
            case "AUDIO_TOO_LARGE" -> messages.send(sender, MessageKey.API_AUDIO_TOO_LARGE, nameTag,
                    Placeholder.unparsed("max", String.valueOf(error.detail("maxMegabytes"))));
            case "AUDIO_TOO_LONG" -> messages.send(sender, MessageKey.API_AUDIO_TOO_LONG, nameTag,
                    Placeholder.unparsed("max", DiscPlaceholders.duration(error.detail("maxDurationSeconds"))));
            case "PACK_TOO_LARGE" -> messages.send(sender, MessageKey.API_PACK_TOO_LARGE, nameTag,
                    Placeholder.unparsed("max", String.valueOf(error.detail("maxPackMegabytes"))));
            case "URL_NOT_ALLOWED" -> messages.send(sender, MessageKey.API_LINK_REFUSED, nameTag, reasonTag);
            case "DOWNLOAD_FAILED" -> messages.send(sender, MessageKey.API_DOWNLOAD_FAILED, nameTag, reasonTag);
            case "NOT_AUDIO_LINK" -> messages.send(sender, MessageKey.API_NOT_AUDIO_LINK);
            case "UNSUPPORTED_AUDIO" -> messages.send(sender, MessageKey.API_UNSUPPORTED_AUDIO, nameTag);
            case "QUEUE_FULL", "STORAGE_FULL", "RATE_LIMITED", "JOB_IN_PROGRESS", "TIMEOUT", "CONVERTER_UNAVAILABLE",
                 "STORAGE_ERROR", "INTERNAL" -> {
                logger.warn("The URLCustomDiscs API could not create {}: {} {}", name, error.code(), error.getMessage());
                messages.send(sender, MessageKey.API_BUSY, nameTag);
            }
            default -> {
                logger.warn("The URLCustomDiscs API could not create {}: {} {}", name, error.code(), error.getMessage());
                messages.send(sender, MessageKey.API_OTHER, nameTag, reasonTag);
            }
        }
    }

    /** A file directly inside the import folder; "../" tricks are refused. */
    private Optional<Path> importFile(String fileName) {
        Path file = importDir.resolve(fileName).normalize();
        if (!file.startsWith(importDir) || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(file);
    }

    private static boolean isAudioFile(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return AUDIO_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    private CompletableFuture<Suggestions> suggestImportFiles(SuggestionsBuilder builder) {
        String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
        try (Stream<Path> files = Files.list(importDir)) {
            files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(CreateCommand::isAudioFile)
                    .filter(fileName -> fileName.toLowerCase(Locale.ROOT).startsWith(typed))
                    .sorted()
                    .forEach(builder::suggest);
        } catch (IOException e) {
            // No import folder yet: no suggestions.
        }
        return builder.buildFuture();
    }
}
