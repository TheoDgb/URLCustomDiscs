package com.urlcustomdiscs.task;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Single place to run work off the main thread (downloads, conversions, HTTP calls)
 * and to come back to the main server thread for anything that touches the game.
 *
 * <pre>{@code
 * tasks.supplyAsync(() -> downloader.download(url))
 *      .thenAcceptAsync(file -> player.getInventory().addItem(disc), tasks.mainThread());
 * }</pre>
 */
public final class TaskService {

    private final Executor mainThread;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /** {@code mainThread} runs a task on the main server thread (the platform's scheduler). */
    public TaskService(Executor mainThread) {
        this.mainThread = mainThread;
    }

    public <T> CompletableFuture<T> supplyAsync(Supplier<T> supplier) {
        return CompletableFuture.supplyAsync(supplier, executor);
    }

    public CompletableFuture<Void> runAsync(Runnable runnable) {
        return CompletableFuture.runAsync(runnable, executor);
    }

    /** Runs on the main server thread, immediately if already on it. */
    public void runSync(Runnable runnable) {
        mainThread.execute(runnable);
    }

    /** Executor for {@code thenXxxAsync(..., tasks.mainThread())}. */
    public Executor mainThread() {
        return this::runSync;
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
