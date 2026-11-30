package com.urlcustomdiscs.api.job;

import com.google.gson.JsonObject;
import com.urlcustomdiscs.api.http.ApiException;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Jobs wait here and a fixed number of workers process them: higher plan priority first, then oldest first.
 *
 * <p>A server can only have one job waiting or running: each job sends the complete disc list, so two at
 * once would race on the same pack. The plugin sends its changes one after another anyway.
 */
public final class JobQueue implements AutoCloseable {

    @FunctionalInterface
    public interface Processor {
        JsonObject process(Job job) throws ApiException;
    }

    /** Results stay readable this long after the end, for the plugin's last poll. */
    private static final Duration KEEP_FINISHED = Duration.ofMinutes(15);

    private static final Comparator<Job> ORDER = Comparator.comparingInt(Job::priority).reversed()
            .thenComparingLong(Job::sequence);

    private final PriorityBlockingQueue<Job> waiting = new PriorityBlockingQueue<>(16, ORDER);
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final Map<Long, Job> activeByServer = new ConcurrentHashMap<>();
    private final ExecutorService workers;
    private final int maxQueued;
    private final Processor processor;
    private final Logger logger;

    public JobQueue(int workerCount, int maxQueued, Processor processor, Logger logger) {
        this.maxQueued = maxQueued;
        this.processor = processor;
        this.logger = logger;
        this.workers = Executors.newFixedThreadPool(workerCount, Thread.ofPlatform().name("job-worker-", 1).factory());
        for (int i = 0; i < workerCount; i++) {
            workers.execute(this::workLoop);
        }
    }

    /** Adds a job. Fails if the server already has one or if the queue is full. */
    public synchronized void submit(Job job) throws ApiException {
        Job active = activeByServer.get(job.serverId());
        if (active != null && !active.isFinished()) {
            throw new ApiException(409, "JOB_IN_PROGRESS", "This server already has a job in progress.",
                    Map.of("job", active.id()));
        }
        if (waiting.size() >= maxQueued) {
            throw new ApiException(503, "QUEUE_FULL", "The API is very busy, try again in a few minutes.");
        }
        jobs.put(job.id(), job);
        activeByServer.put(job.serverId(), job);
        waiting.add(job);
    }

    /** True while the server has a job waiting or running. */
    public boolean hasActive(long serverId) {
        Job active = activeByServer.get(serverId);
        return active != null && !active.isFinished();
    }

    public Optional<Job> get(String id) {
        return Optional.ofNullable(jobs.get(id));
    }

    /** 1 = next to run. 0 when the job is not waiting. */
    public int position(Job job) {
        if (job.state() != Job.State.QUEUED) {
            return 0;
        }
        int ahead = 0;
        for (Job other : waiting) {
            if (ORDER.compare(other, job) < 0) {
                ahead++;
            }
        }
        return ahead + 1;
    }

    public int waitingCount() {
        return waiting.size();
    }

    /** Forgets old finished jobs. */
    public void cleanUp() {
        Instant limit = Instant.now().minus(KEEP_FINISHED);
        jobs.values().removeIf(job -> job.isFinished() && job.finishedAt().isBefore(limit));
        activeByServer.values().removeIf(Job::isFinished);
    }

    private void workLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            Job job;
            try {
                job = waiting.take();
            } catch (InterruptedException e) {
                return;
            }
            run(job);
        }
    }

    private void run(Job job) {
        job.start();
        long start = System.nanoTime();
        try {
            job.succeed(processor.process(job));
            logger.info("Job {} (server {}) done in {} ms.", job.id(), job.serverId(), elapsedMillis(start));
        } catch (ApiException e) {
            job.fail(e);
            logger.info("Job {} (server {}) refused: {} {}", job.id(), job.serverId(), e.code(), e.getMessage());
        } catch (RuntimeException e) {
            job.fail(ApiException.internal());
            logger.error("Job {} (server {}) crashed.", job.id(), job.serverId(), e);
        } finally {
            if (job.uploadedAudio() != null) {
                try {
                    Files.deleteIfExists(job.uploadedAudio());
                } catch (IOException ignored) {
                    // the uploads folder is emptied at startup
                }
            }
        }
    }

    private static long elapsedMillis(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    @Override
    public void close() {
        workers.shutdownNow();
        try {
            workers.awaitTermination(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
