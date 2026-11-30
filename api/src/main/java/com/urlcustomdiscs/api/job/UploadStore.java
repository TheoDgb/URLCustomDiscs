package com.urlcustomdiscs.api.job;

import com.urlcustomdiscs.api.http.ApiException;
import com.urlcustomdiscs.api.util.Tokens;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Audio files received by POST /v3/uploads, waiting for the job that uses them.
 * A file belongs to the server that sent it and expires if no job takes it.
 */
public final class UploadStore {

    /** A plugin uploads then submits right away: more than this waiting means something is wrong. */
    private static final int MAX_WAITING_PER_SERVER = 2;

    private record Upload(long serverId, Path file, Instant expiresAt) {
    }

    private final Map<String, Upload> uploads = new ConcurrentHashMap<>();
    private final Path directory;
    private final Duration expiry;

    public UploadStore(Path directory, Duration expiry) throws IOException {
        this.directory = directory;
        this.expiry = expiry;
        // Uploads do not survive a restart: start clean.
        PackJob.deleteRecursively(directory);
        Files.createDirectories(directory);
    }

    /** Reserves a file for a new upload. The caller writes it, then calls {@link #register}. */
    public synchronized Path newFile(long serverId) throws ApiException, IOException {
        long waiting = uploads.values().stream().filter(upload -> upload.serverId() == serverId).count();
        if (waiting >= MAX_WAITING_PER_SERVER) {
            throw new ApiException(429, "TOO_MANY_UPLOADS", "Too many uploaded files waiting, submit or wait a few minutes.");
        }
        return Files.createTempFile(directory, "upload-", ".bin");
    }

    public String register(long serverId, Path file) {
        String id = Tokens.randomHex(16);
        uploads.put(id, new Upload(serverId, file, Instant.now().plus(expiry)));
        return id;
    }

    /** Hands the file over to a job: it is no longer tracked here. */
    public Path take(String id, long serverId) throws ApiException {
        Upload upload = uploads.get(id);
        if (upload == null || upload.serverId() != serverId || !uploads.remove(id, upload)) {
            throw new ApiException(404, "UPLOAD_NOT_FOUND", "Unknown or expired upload, send the file again.");
        }
        return upload.file();
    }

    /** Puts back a file whose job was refused before starting (queue full...). */
    public void giveBack(String id, long serverId, Path file) {
        uploads.put(id, new Upload(serverId, file, Instant.now().plus(expiry)));
    }

    public void deleteExpired() {
        Instant now = Instant.now();
        uploads.entrySet().removeIf(entry -> {
            if (entry.getValue().expiresAt().isAfter(now)) {
                return false;
            }
            try {
                Files.deleteIfExists(entry.getValue().file());
            } catch (IOException ignored) {
                // emptied at startup anyway
            }
            return true;
        });
    }
}
