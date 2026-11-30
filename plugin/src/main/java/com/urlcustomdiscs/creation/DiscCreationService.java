package com.urlcustomdiscs.creation;

import com.urlcustomdiscs.audio.AudioConversionException;
import com.urlcustomdiscs.audio.AudioConverter;
import com.urlcustomdiscs.audio.AudioDownloader;
import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.audio.ConvertedAudio;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.pack.PackService;
import com.urlcustomdiscs.task.TaskService;
import com.urlcustomdiscs.tool.ToolManager;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.IntConsumer;

/**
 * Self-hosted creation ({@link DiscCreator}), in order:
 * <ol>
 *   <li>(URL only) download the audio (background thread);</li>
 *   <li>convert it (background thread);</li>
 *   <li>create or overwrite the disc (main thread: it notifies jukeboxes and inventories);</li>
 *   <li>store the .ogg in the library, then rebuild the pack (pack thread).</li>
 * </ol>
 * The disc is only saved once the audio is converted, so a failed download or conversion changes nothing.
 * Failures arrive as a {@link CompletionException} whose cause is an
 * {@link AudioConversionException}, a {@link DiscException} or an I/O error.
 */
public final class DiscCreationService implements DiscCreator {

    private final AudioDownloader downloader;
    private final AudioConverter converter;
    private final AudioLibrary library;
    private final DiscService discs;
    private final PackService packs;
    private final ToolManager tools;
    private final TaskService tasks;
    private final Path tempDir;

    public DiscCreationService(AudioDownloader downloader, AudioConverter converter, AudioLibrary library,
                               DiscService discs, PackService packs, ToolManager tools, TaskService tasks, Path tempDir) {
        this.downloader = downloader;
        this.converter = converter;
        this.library = library;
        this.discs = discs;
        this.packs = packs;
        this.tools = tools;
        this.tasks = tasks;
        this.tempDir = tempDir;
    }

    @Override
    public Optional<MessageKey> unavailable() {
        return tools.isPreparing() ? Optional.of(MessageKey.CREATE_TOOLS_INSTALLING) : Optional.empty();
    }

    /** yt-dlp handles almost any site. */
    @Override
    public Optional<MessageKey> refuseUrl(URI url) {
        return Optional.empty();
    }

    @Override
    public CompletableFuture<CreationResult> createFromFile(String name, AudioMode mode, Path source, UUID creator,
                                                            IntConsumer onQueued) {
        return createFromSource(name, mode, source, creator);
    }

    @Override
    public CompletableFuture<CreationResult> createFromUrl(String name, AudioMode mode, URI url, UUID creator,
                                                           IntConsumer onQueued) {
        return tasks.supplyAsync(() -> download(url))
                .thenCompose(downloaded -> createFromSource(name, mode, downloaded, creator)
                        .whenComplete((result, error) -> deleteQuietly(downloaded)));
    }

    private CompletableFuture<CreationResult> createFromSource(String name, AudioMode mode, Path source, UUID creator) {
        return tasks.supplyAsync(() -> convert(source, mode))
                .thenApplyAsync(audio -> save(name, mode, audio, creator), tasks.mainThread())
                .thenCompose(saved -> packs.run(() -> library.store(saved.disc().id(), saved.audio().file()))
                        .thenCompose(stored -> packs.requestBuild())
                        .thenApply(build -> new CreationResult(saved.disc(), saved.replaced(), build.discCount())));
    }

    private record Saved(Disc disc, boolean replaced, ConvertedAudio audio) {
    }

    private Path download(URI url) {
        try {
            return tools.use(() -> downloader.download(url));
        } catch (AudioConversionException e) {
            throw new CompletionException(e);
        }
    }

    private ConvertedAudio convert(Path source, AudioMode mode) {
        try {
            return tools.use(() -> converter.convert(source, mode, tempDir));
        } catch (AudioConversionException e) {
            throw new CompletionException(e);
        }
    }

    private Saved save(String name, AudioMode mode, ConvertedAudio audio, UUID creator) {
        try {
            DiscService.SaveResult result = discs.createOrReplace(name, mode, audio.durationSeconds(), DiscStatus.READY, creator);
            return new Saved(result.disc(), result.replaced(), audio);
        } catch (DiscException e) {
            deleteQuietly(audio.file());
            throw new CompletionException(e);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // temp/ is emptied at the next startup anyway
        }
    }
}
