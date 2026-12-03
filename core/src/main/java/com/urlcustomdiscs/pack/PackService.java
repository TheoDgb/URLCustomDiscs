package com.urlcustomdiscs.pack;

import com.urlcustomdiscs.disc.DiscService;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Runs every pack build and every library file change on ONE background thread, one after the other:
 * two creations at the same time can never corrupt the pack, and a file is never replaced while it is
 * being zipped.
 *
 * <p>Build requests are merged: ten requests while a build waits in the queue give one build.
 */
public final class PackService {

    /** Notified on the pack thread after each successful build, before the build's future completes. */
    @FunctionalInterface
    public interface BuildListener {
        void onBuilt(PackBuild build);
    }

    /** A file operation run on the pack thread. */
    @FunctionalInterface
    public interface PackTask {
        void run() throws Exception;
    }

    private final JavaPackBuilder builder;
    private final DiscService discs;
    private final Path output;
    private final Path tempDir;
    private final Logger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "URLCustomDiscs-pack");
        thread.setDaemon(true);
        return thread;
    });

    private final List<BuildListener> listeners = new CopyOnWriteArrayList<>();
    private CompletableFuture<PackBuild> queuedBuild;
    private volatile PackBuild latest;

    public PackService(JavaPackBuilder builder, DiscService discs, Path output, Path tempDir, Logger logger) {
        this.builder = builder;
        this.discs = discs;
        this.output = output;
        this.tempDir = tempDir;
        this.logger = logger;
    }

    public void addBuildListener(BuildListener listener) {
        listeners.add(listener);
    }

    /** Queues a file operation; it runs before any build requested after it. */
    public CompletableFuture<Void> run(PackTask task) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                task.run();
                future.complete(null);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /** Requests a rebuild. Reuses the build already waiting in the queue, if any. */
    public synchronized CompletableFuture<PackBuild> requestBuild() {
        if (queuedBuild != null) {
            return queuedBuild;
        }
        CompletableFuture<PackBuild> future = new CompletableFuture<>();
        queuedBuild = future;
        executor.execute(() -> {
            synchronized (this) {
                // From now on, a new request needs a new build: this one already read the disc list.
                queuedBuild = null;
            }
            try {
                PackBuild build = builder.build(discs.all(), output, tempDir);
                latest = build;
                logger.info("Java resource pack built: {} disc(s), SHA-1 {}.", build.discCount(), build.sha1());
                if (!build.missingAudio().isEmpty()) {
                    logger.warn("Discs left out of the pack, no audio in library/: {}", build.missingAudio());
                }
                for (BuildListener listener : listeners) {
                    try {
                        listener.onBuilt(build);
                    } catch (RuntimeException e) {
                        logger.error("Error after the pack build", e);
                    }
                }
                future.complete(build);
            } catch (Exception e) {
                logger.error("Could not build the Java resource pack.", e);
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    public Optional<PackBuild> latest() {
        return Optional.ofNullable(latest);
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
