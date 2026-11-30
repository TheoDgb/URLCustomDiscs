package com.urlcustomdiscs.api.storage;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Where packs are hosted for players to download. Keys look like {@code v3/<publicId>/java-<sha1>.zip}:
 * a new content gets a new key, so no cache (Cloudflare's or the client's) ever serves an old pack.
 */
public interface PackStorage {

    void upload(String key, Path file, String contentType) throws IOException;

    /** Copies the object into {@code target}. Returns false if it does not exist. */
    boolean download(String key, Path target) throws IOException;

    /** Does nothing if the object does not exist. */
    void delete(String key) throws IOException;

    /** Address players download the object from. */
    String publicUrl(String key);
}
