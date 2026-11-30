package com.urlcustomdiscs.audio;

import java.nio.file.Path;

/** A converted .ogg waiting in temp/, and its real length. */
public record ConvertedAudio(Path file, double durationSeconds) {
}
