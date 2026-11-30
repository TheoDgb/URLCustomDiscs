package com.urlcustomdiscs.creation;

import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.message.MessageKey;

import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;

/**
 * Creates a disc from audio: {@link DiscCreationService} on this server (self-hosted), or
 * {@link com.urlcustomdiscs.remote.ApiDiscCreator} through the URLCustomDiscs API.
 *
 * <p>The disc is only saved once its audio is ready, so a failure changes nothing. Failures arrive as a
 * {@link java.util.concurrent.CompletionException} whose cause says what went wrong.
 */
public interface DiscCreator {

    /** @param packDiscCount discs in the pack after this creation. */
    record CreationResult(Disc disc, boolean replaced, int packDiscCount) {
    }

    /** Why no creation can start right now (tools still installing, API not reached yet), or empty. */
    Optional<MessageKey> unavailable();

    /** Why this link cannot be used in this mode, or empty. */
    Optional<MessageKey> refuseUrl(URI url);

    /**
     * @param onQueued called with the position in the API queue when the creation has to wait (any thread).
     */
    CompletableFuture<CreationResult> createFromFile(String name, AudioMode mode, Path source, UUID creator, IntConsumer onQueued);

    CompletableFuture<CreationResult> createFromUrl(String name, AudioMode mode, URI url, UUID creator, IntConsumer onQueued);
}
