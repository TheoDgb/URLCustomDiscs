package com.urlcustomdiscs.api.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Packs in a local folder, served by the API itself under /files/. For tests without Cloudflare. */
public final class LocalStorage implements PackStorage {

    public static final String URL_PREFIX = "/files/";

    private final Path directory;
    private final String publicUrl;

    public LocalStorage(Path directory, String publicUrl) {
        this.directory = directory.toAbsolutePath().normalize();
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @Override
    public void upload(String key, Path file, String contentType) throws IOException {
        Path target = resolve(key);
        Files.createDirectories(target.getParent());
        Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public boolean download(String key, Path target) throws IOException {
        Path source = resolve(key);
        if (!Files.isRegularFile(source)) {
            return false;
        }
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        return true;
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(resolve(key));
    }

    @Override
    public String publicUrl(String key) {
        return publicUrl + URL_PREFIX + key;
    }

    /** The file of a key, or null if the key points outside the folder ("../"). Used by the /files/ route too. */
    public Path file(String key) {
        Path file = directory.resolve(key).normalize();
        return file.startsWith(directory) ? file : null;
    }

    private Path resolve(String key) throws IOException {
        Path file = file(key);
        if (file == null) {
            throw new IOException("Invalid storage key: " + key);
        }
        return file;
    }
}
