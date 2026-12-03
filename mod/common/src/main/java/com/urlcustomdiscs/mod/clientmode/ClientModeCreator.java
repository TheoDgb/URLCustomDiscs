package com.urlcustomdiscs.mod.clientmode;

import com.urlcustomdiscs.audio.AudioConversionException;
import com.urlcustomdiscs.audio.AudioDownloader;
import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.mod.audio.AudioFiles;
import com.urlcustomdiscs.task.TaskService;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;

/**
 * Client mode creation: no conversion. The file is checked (it must play on the players' side, and its length is
 * measured), stored as it is, then the disc is saved and every player gets the new catalog. Failures arrive as a
 * {@link CompletionException} whose cause is an {@link AudioConversionException} (unreadable file), a
 * {@link TooLargeException}, a {@link DiscException} or an I/O error.
 */
public final class ClientModeCreator implements DiscCreator {

    /** The file is over client.max-file-size-mb. */
    public static final class TooLargeException extends Exception {
        private final long sizeMb;
        private final long maxMb;

        TooLargeException(long sizeMb, long maxMb) {
            super(sizeMb + " MB, max " + maxMb + " MB");
            this.sizeMb = sizeMb;
            this.maxMb = maxMb;
        }

        public long sizeMb() {
            return sizeMb;
        }

        public long maxMb() {
            return maxMb;
        }
    }

    private final AudioDownloader downloader;
    private final ClientAudioStore store;
    private final DiscService discs;
    private final TaskService tasks;
    private final LongSupplier maxFileSizeMb;
    private final Runnable onChanged;

    /** @param onChanged called on the server thread after a disc got its new audio (sends the catalog). */
    public ClientModeCreator(AudioDownloader downloader, ClientAudioStore store, DiscService discs, TaskService tasks,
                             LongSupplier maxFileSizeMb, Runnable onChanged) {
        this.downloader = downloader;
        this.store = store;
        this.discs = discs;
        this.tasks = tasks;
        this.maxFileSizeMb = maxFileSizeMb;
        this.onChanged = onChanged;
    }

    @Override
    public Optional<MessageKey> unavailable() {
        return Optional.empty();
    }

    /** Players decode the file themselves: only direct links to OGG, MP3, WAV or FLAC files (no yt-dlp). */
    @Override
    public Optional<MessageKey> refuseUrl(URI url) {
        return AudioDownloader.isDirectAudioUrl(url) ? Optional.empty() : Optional.of(MessageKey.CLIENT_NOT_AUDIO_LINK);
    }

    @Override
    public CompletableFuture<CreationResult> createFromFile(String name, AudioMode mode, Path source, UUID creator,
                                                            IntConsumer onQueued) {
        return createFromSource(name, mode, source, creator);
    }

    @Override
    public CompletableFuture<CreationResult> createFromUrl(String name, AudioMode mode, URI url, UUID creator,
                                                           IntConsumer onQueued) {
        return tasks.supplyAsync(() -> {
                    try {
                        return downloader.download(url);
                    } catch (AudioConversionException e) {
                        throw new CompletionException(e);
                    }
                })
                .thenCompose(downloaded -> createFromSource(name, mode, downloaded, creator)
                        .whenComplete((result, error) -> deleteQuietly(downloaded)));
    }

    private record Checked(AudioFiles.Info info, ClientAudioStore.Entry entry) {
    }

    private CompletableFuture<CreationResult> createFromSource(String name, AudioMode mode, Path source, UUID creator) {
        return tasks.supplyAsync(() -> check(source))
                .thenApplyAsync(checked -> {
                    try {
                        DiscService.SaveResult saved = discs.createOrReplace(name, mode,
                                checked.info().durationSeconds(), DiscStatus.READY, creator);
                        store.assign(saved.disc().id(), checked.entry());
                        onChanged.run();
                        return new CreationResult(saved.disc(), saved.replaced(), discs.all().size());
                    } catch (DiscException | IOException e) {
                        store.discard(checked.entry());
                        throw new CompletionException(e);
                    }
                }, tasks.mainThread());
    }

    /** Size, then a full read of the file (background thread). */
    private Checked check(Path source) {
        try {
            long maxMb = maxFileSizeMb.getAsLong();
            long size = Files.size(source);
            if (maxMb > 0 && size > maxMb * 1024 * 1024) {
                throw new TooLargeException(Math.round(size / 1048576.0), maxMb);
            }
            AudioFiles.Info info;
            try {
                info = AudioFiles.probe(source);
            } catch (IOException e) {
                throw new AudioConversionException(AudioConversionException.Reason.FAILED, e.getMessage(), e);
            }
            return new Checked(info, store.importFile(source, info.format()));
        } catch (TooLargeException | AudioConversionException | IOException e) {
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
