package com.urlcustomdiscs.api.job;

import com.google.gson.JsonObject;
import com.urlcustomdiscs.api.http.ApiException;

import java.nio.file.Path;
import java.time.Instant;

/** One request to rebuild a server's packs, from the queue to its result. Kept in memory only. */
public final class Job {

    public enum State { QUEUED, RUNNING, DONE, FAILED }

    private final String id;
    private final long serverId;
    private final String plan;
    private final int priority;
    private final long sequence;
    private final JobRequest request;
    private final Path uploadedAudio;
    private final Instant createdAt = Instant.now();

    private volatile State state = State.QUEUED;
    private volatile JsonObject result;
    private volatile ApiException error;
    private volatile Instant finishedAt;

    /** @param uploadedAudio the file from POST /v3/uploads, now owned by this job; null for a link or no audio. */
    public Job(String id, long serverId, String plan, int priority, long sequence, JobRequest request, Path uploadedAudio) {
        this.id = id;
        this.serverId = serverId;
        this.plan = plan;
        this.priority = priority;
        this.sequence = sequence;
        this.request = request;
        this.uploadedAudio = uploadedAudio;
    }

    public String id() {
        return id;
    }

    public long serverId() {
        return serverId;
    }

    public String plan() {
        return plan;
    }

    public int priority() {
        return priority;
    }

    public long sequence() {
        return sequence;
    }

    public JobRequest request() {
        return request;
    }

    public Path uploadedAudio() {
        return uploadedAudio;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public State state() {
        return state;
    }

    public JsonObject result() {
        return result;
    }

    public ApiException error() {
        return error;
    }

    public Instant finishedAt() {
        return finishedAt;
    }

    public boolean isFinished() {
        return state == State.DONE || state == State.FAILED;
    }

    void start() {
        state = State.RUNNING;
    }

    void succeed(JsonObject result) {
        this.result = result;
        this.finishedAt = Instant.now();
        this.state = State.DONE;
    }

    void fail(ApiException error) {
        this.error = error;
        this.finishedAt = Instant.now();
        this.state = State.FAILED;
    }
}
