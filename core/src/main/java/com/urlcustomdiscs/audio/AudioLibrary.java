package com.urlcustomdiscs.audio;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * library/: the final .ogg of every disc, named after its internal id. With data/discs.json it is
 * the source of truth: the resource packs are rebuilt from it at any time.
 *
 * <p>Only touched from the pack build thread, so a file is never replaced while a pack is being zipped.
 */
public final class AudioLibrary {

    private final Path directory;

    public AudioLibrary(Path directory) {
        this.directory = directory;
    }

    public Path file(String discId) {
        return directory.resolve(discId + ".ogg");
    }

    public boolean contains(String discId) {
        return Files.isRegularFile(file(discId));
    }

    /** Moves a converted file into the library, replacing the disc's previous audio. */
    public void store(String discId, Path convertedFile) throws IOException {
        Files.createDirectories(directory);
        Path target = file(discId);
        try {
            Files.move(convertedFile, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(convertedFile, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void delete(String discId) throws IOException {
        Files.deleteIfExists(file(discId));
    }
}
