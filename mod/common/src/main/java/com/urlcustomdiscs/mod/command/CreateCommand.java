package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.urlcustomdiscs.audio.AudioConversionException;
import com.urlcustomdiscs.config.HostingMode;
import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscNames;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.clientmode.ClientModeCreator;
import com.urlcustomdiscs.mod.disc.DiscItems;
import com.urlcustomdiscs.mod.message.ModDiscPlaceholders;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.remote.ApiError;
import com.urlcustomdiscs.mod.message.text.Placeholder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

/**
 * {@code /customdisc create <mono|stereo> <name> <link or file>} (plugin: CreateCommand): a link (in API mode,
 * a direct link to an audio file; self-hosted, also YouTube, SoundCloud...), or a file of
 * config/urlcustomdiscs/import. The name is one word or "quoted"; the
 * source is the rest of the line. Recreating an existing name overwrites that disc.
 */
public final class CreateCommand implements SubCommand {

    private static final List<String> AUDIO_EXTENSIONS = List.of(".mp3", ".ogg", ".wav");
    /** Self-hosted (FFmpeg) and client mode also read FLAC. */
    private static final List<String> AUDIO_EXTENSIONS_WITH_FLAC = List.of(".mp3", ".ogg", ".wav", ".flac");

    private final CommandContextSupport support;

    public CreateCommand(CommandContextSupport support) {
        this.support = support;
    }

    @Override
    public String name() {
        return "create";
    }

    @Override
    public ModPermissions.Action permission() {
        // Players without CREATE_FILE still see the command: the source decides which right is needed.
        return ModPermissions.Action.CREATE_URL;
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
                    .requires(support.services().permissions().commandRequirement(ModPermissions.Action.create(mode)))
                    .then(Commands.argument("name", ModArguments.string())
                            .then(Commands.argument("source", ModArguments.greedyString())
                                    .suggests(ModSuggestions.of(this::suggestImportFiles))
                                    .executes(ctx -> create(ctx.getSource(), mode,
                                            StringArgumentType.getString(ctx, "name"),
                                            StringArgumentType.getString(ctx, "source"))))));
        }
        return root;
    }

    private int create(CommandSourceStack source, AudioMode mode, String rawName, String rawSource) {
        var services = support.services();
        var messages = services.messages();
        var permissions = services.permissions();
        String sourceText = rawSource.strip();
        boolean isUrl = sourceText.regionMatches(true, 0, "http://", 0, 7)
                || sourceText.regionMatches(true, 0, "https://", 0, 8);

        if (!permissions.has(source, isUrl ? ModPermissions.Action.CREATE_URL : ModPermissions.Action.CREATE_FILE)) {
            messages.send(source, MessageKey.ERROR_NO_PERMISSION);
            return 0;
        }
        if (!permissions.has(source, ModPermissions.Action.create(mode))) {
            messages.send(source, MessageKey.ERROR_NO_PERMISSION_MODE, Placeholder.unparsed("mode", mode.id()));
            return 0;
        }
        Optional<String> name = DiscNames.clean(rawName);
        if (name.isEmpty()) {
            messages.send(source, MessageKey.ERROR_INVALID_NAME);
            return 0;
        }
        Optional<Disc> existing = services.discs().findByName(name.get());
        if (existing.isPresent() && !permissions.canOverwrite(source, existing.get())) {
            if (permissions.ownsOrBypasses(source, existing.get())) {
                messages.send(source, MessageKey.ERROR_NO_PERMISSION);
            } else {
                support.sendNotOwner(source, existing.get());
            }
            return 0;
        }
        DiscCreator creation = services.creator();
        if (creation == null) {
            messages.send(source, MessageKey.API_UNREACHABLE, Placeholder.unparsed("name", name.get()));
            return 0;
        }
        Optional<MessageKey> unavailable = creation.unavailable();
        if (unavailable.isPresent()) {
            messages.send(source, unavailable.get());
            return 0;
        }

        ServerPlayer player = source.getPlayer();
        UUID creator = player == null ? null : player.getUUID();
        IntConsumer onQueued = position -> services.mainThread().execute(() ->
                messages.send(source, MessageKey.CREATE_QUEUED, Placeholder.unparsed("position", String.valueOf(position))));
        CompletableFuture<DiscCreator.CreationResult> creationFuture;

        if (isUrl) {
            Optional<URI> url = parseUrl(sourceText);
            if (url.isEmpty()) {
                messages.send(source, MessageKey.CREATE_INVALID_URL);
                return 0;
            }
            Optional<MessageKey> refused = creation.refuseUrl(url.get());
            if (refused.isPresent()) {
                messages.send(source, refused.get());
                return 0;
            }
            messages.send(source, MessageKey.CREATE_DOWNLOADING, Placeholder.unparsed("name", name.get()));
            creationFuture = creation.createFromUrl(name.get(), mode, url.get(), creator, onQueued);
        } else {
            if (!isAudioFile(sourceText)) {
                messages.send(source, services.mode() == HostingMode.CLIENT
                        ? MessageKey.CLIENT_UNSUPPORTED_FORMAT : MessageKey.CREATE_UNSUPPORTED_FORMAT);
                return 0;
            }
            Optional<Path> file = importFile(sourceText);
            if (file.isEmpty()) {
                messages.send(source, MessageKey.CREATE_FILE_NOT_FOUND, Placeholder.unparsed("file", sourceText));
                return 0;
            }
            messages.send(source, MessageKey.CREATE_STARTED,
                    Placeholder.unparsed("name", name.get()), Placeholder.unparsed("file", sourceText));
            creationFuture = creation.createFromFile(name.get(), mode, file.get(), creator, onQueued);
        }

        creationFuture.whenCompleteAsync((result, error) -> {
            if (error != null) {
                reportFailure(source, name.get(), error);
            } else {
                reportSuccess(source, player, result);
            }
        }, services.mainThread());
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

    private void reportSuccess(CommandSourceStack source, ServerPlayer player, DiscCreator.CreationResult result) {
        var services = support.services();
        Disc disc = result.disc();
        services.messages().send(source, result.replaced() ? MessageKey.CREATE_REPLACED : MessageKey.CREATE_CREATED,
                support.placeholders(disc, source));
        if (!result.replaced() && services.config().giveToCreator() && player != null && !player.hasDisconnected()) {
            ItemStack item = DiscItems.create(source.getServer().registryAccess(), disc.id(), disc.slot(), disc.displayName());
            if (!player.getInventory().add(item)) {
                DiscItems.dropAt(player, item);
            }
            services.messages().send(player, MessageKey.CREATE_GIVEN);
        }
        // Otherwise players receive the new pack automatically.
        if (services.mode() == HostingMode.SELF_HOSTED && services.hosting() == PackHosting.NONE) {
            services.messages().send(source, MessageKey.CREATE_PACK_READY,
                    Placeholder.unparsed("count", String.valueOf(result.packDiscCount())));
        }
    }

    private void reportFailure(CommandSourceStack source, String name, Throwable error) {
        var services = support.services();
        var messages = services.messages();
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        switch (cause) {
            case AudioConversionException conversion when conversion.reason() == AudioConversionException.Reason.TOOL_NOT_FOUND ->
                    messages.send(source, MessageKey.CREATE_TOOL_MISSING, Placeholder.unparsed("tool", conversion.getMessage()));
            case AudioConversionException conversion -> {
                services.logger().warn("Conversion failed for {}: {}", name, conversion.getMessage());
                messages.send(source, MessageKey.CREATE_FAILED,
                        Placeholder.unparsed("name", name), Placeholder.unparsed("reason", conversion.getMessage()));
            }
            case ClientModeCreator.TooLargeException tooLarge -> messages.send(source, MessageKey.CLIENT_TOO_LARGE,
                    Placeholder.unparsed("name", name), Placeholder.unparsed("size", String.valueOf(tooLarge.sizeMb())),
                    Placeholder.unparsed("max", String.valueOf(tooLarge.maxMb())));
            case DiscException disc -> support.sendError(source, disc);
            case ApiError api -> reportApiError(source, name, api);
            default -> {
                services.logger().error("Could not create disc {}", name, cause);
                messages.send(source, MessageKey.CREATE_FAILED,
                        Placeholder.unparsed("name", name), Placeholder.unparsed("reason", "see the console"));
            }
        }
    }

    private void reportApiError(CommandSourceStack source, String name, ApiError error) {
        var services = support.services();
        var messages = services.messages();
        var nameTag = Placeholder.unparsed("name", name);
        var reasonTag = Placeholder.unparsed("reason", error.getMessage());
        switch (error.code()) {
            case ApiError.UNREACHABLE -> {
                services.logger().warn("Could not reach the URLCustomDiscs API: {}", error.getMessage());
                messages.send(source, MessageKey.API_UNREACHABLE, nameTag);
            }
            case "DISC_LIMIT" -> messages.send(source, MessageKey.API_DISC_LIMIT, nameTag,
                    Placeholder.unparsed("max", String.valueOf(error.detail("maxDiscs"))));
            case "AUDIO_TOO_LARGE" -> messages.send(source, MessageKey.API_AUDIO_TOO_LARGE, nameTag,
                    Placeholder.unparsed("max", String.valueOf(error.detail("maxMegabytes"))));
            case "AUDIO_TOO_LONG" -> messages.send(source, MessageKey.API_AUDIO_TOO_LONG, nameTag,
                    Placeholder.unparsed("max", ModDiscPlaceholders.duration(error.detail("maxDurationSeconds"))));
            case "PACK_TOO_LARGE" -> messages.send(source, MessageKey.API_PACK_TOO_LARGE, nameTag,
                    Placeholder.unparsed("max", String.valueOf(error.detail("maxPackMegabytes"))));
            case "URL_NOT_ALLOWED" -> messages.send(source, MessageKey.API_LINK_REFUSED, nameTag, reasonTag);
            case "DOWNLOAD_FAILED" -> messages.send(source, MessageKey.API_DOWNLOAD_FAILED, nameTag, reasonTag);
            case "NOT_AUDIO_LINK" -> messages.send(source, MessageKey.API_NOT_AUDIO_LINK);
            case "UNSUPPORTED_AUDIO" -> messages.send(source, MessageKey.API_UNSUPPORTED_AUDIO, nameTag);
            case "QUEUE_FULL", "STORAGE_FULL", "RATE_LIMITED", "JOB_IN_PROGRESS", "TIMEOUT", "CONVERTER_UNAVAILABLE",
                 "STORAGE_ERROR", "INTERNAL" -> {
                services.logger().warn("The URLCustomDiscs API could not create {}: {} {}", name, error.code(), error.getMessage());
                messages.send(source, MessageKey.API_BUSY, nameTag);
            }
            default -> {
                services.logger().warn("The URLCustomDiscs API could not create {}: {} {}", name, error.code(), error.getMessage());
                messages.send(source, MessageKey.API_OTHER, nameTag, reasonTag);
            }
        }
    }

    /** A file directly inside the import folder; "../" tricks are refused. */
    private Optional<Path> importFile(String fileName) {
        Path importDir = support.services().importFolder().toAbsolutePath().normalize();
        Path file = importDir.resolve(fileName).normalize();
        if (!file.startsWith(importDir) || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(file);
    }

    private boolean isAudioFile(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        List<String> extensions = support.services().mode() == HostingMode.API ? AUDIO_EXTENSIONS : AUDIO_EXTENSIONS_WITH_FLAC;
        return extensions.stream().anyMatch(lower::endsWith);
    }

    private CompletableFuture<Suggestions> suggestImportFiles(CommandSourceStack source, SuggestionsBuilder builder) {
        if (source == null || !support.services().permissions().has(source, ModPermissions.Action.CREATE_FILE)) {
            return builder.buildFuture();
        }
        String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
        try (Stream<Path> files = Files.list(support.services().importFolder())) {
            files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(this::isAudioFile)
                    .filter(fileName -> fileName.toLowerCase(Locale.ROOT).startsWith(typed))
                    .sorted()
                    .forEach(builder::suggest);
        } catch (IOException e) {
            // No import folder: no suggestions.
        }
        return builder.buildFuture();
    }
}
