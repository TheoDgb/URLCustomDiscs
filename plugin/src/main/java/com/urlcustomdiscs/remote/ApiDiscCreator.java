package com.urlcustomdiscs.remote;

import com.urlcustomdiscs.creation.DiscCreator;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.message.MessageKey;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;

/** Creation through the URLCustomDiscs API: the audio is sent (file) or fetched by the API (direct link). */
public final class ApiDiscCreator implements DiscCreator {

    /** Pages, not audio files: only self-hosted mode (yt-dlp) can read them. */
    private static final List<String> PAGE_HOSTS = List.of("youtube.com", "youtu.be", "soundcloud.com", "spotify.com",
            "deezer.com", "music.apple.com", "bandcamp.com", "twitch.tv", "vimeo.com", "dailymotion.com", "tiktok.com");

    private final ApiSync sync;

    public ApiDiscCreator(ApiSync sync) {
        this.sync = sync;
    }

    @Override
    public Optional<MessageKey> unavailable() {
        return Optional.empty();
    }

    @Override
    public Optional<MessageKey> refuseUrl(URI url) {
        String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
        for (String page : PAGE_HOSTS) {
            if (host.equals(page) || host.endsWith("." + page)) {
                return Optional.of(MessageKey.CREATE_API_DIRECT_LINK_ONLY);
            }
        }
        return Optional.empty();
    }

    @Override
    public CompletableFuture<CreationResult> createFromFile(String name, AudioMode mode, Path source, UUID creator,
                                                            IntConsumer onQueued) {
        return sync.create(name, mode, source, null, creator, onQueued);
    }

    @Override
    public CompletableFuture<CreationResult> createFromUrl(String name, AudioMode mode, URI url, UUID creator,
                                                           IntConsumer onQueued) {
        return sync.create(name, mode, null, url, creator, onQueued);
    }
}
