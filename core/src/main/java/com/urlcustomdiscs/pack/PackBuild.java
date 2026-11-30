package com.urlcustomdiscs.pack;

import java.nio.file.Path;
import java.util.List;

/**
 * Result of a resource pack build.
 *
 * @param file        the zip.
 * @param sha1        hex SHA-1 of the zip, sent to players so they only download a changed pack.
 * @param discCount   discs included.
 * @param missingAudio ids of discs skipped because their .ogg is not in the library (e.g. debug discs).
 */
public record PackBuild(Path file, String sha1, int discCount, List<String> missingAudio) {
}
