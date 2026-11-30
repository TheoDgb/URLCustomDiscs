package com.urlcustomdiscs.audio;

import com.urlcustomdiscs.disc.AudioMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Converts any audio file to what Minecraft plays: Ogg Vorbis, 44.1 kHz, mono (positional,
 * heard around the jukebox) or stereo (same volume everywhere). Blocking: never call it on the main thread.
 */
public final class AudioConverter {

    /** Commands or full paths of the tools. */
    public record Tools(String ffmpeg, String ffprobe) {
    }

    private static final Duration CONVERSION_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(30);
    private static final int MAX_ERROR_LENGTH = 300;

    private final Supplier<Tools> tools;

    /** {@code tools} is read at each conversion, so a config reload applies immediately. */
    public AudioConverter(Supplier<Tools> tools) {
        this.tools = tools;
    }

    /** Converts {@code input} into a new .ogg file inside {@code outputDir}. */
    public ConvertedAudio convert(Path input, AudioMode mode, Path outputDir) throws AudioConversionException {
        return convert(input, mode, outputDir, 0);
    }

    /**
     * Same, but stops after {@code maxSeconds} + 1 s of audio when {@code maxSeconds} is positive: a file that
     * is too long is not converted whole just to be refused. The caller compares the returned duration with its limit.
     */
    public ConvertedAudio convert(Path input, AudioMode mode, Path outputDir, double maxSeconds) throws AudioConversionException {
        Tools current = tools.get();
        Path output = outputDir.resolve("convert-" + UUID.randomUUID() + ".ogg");

        List<String> command = new ArrayList<>(List.of(
                current.ffmpeg(), "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
                "-i", input.toAbsolutePath().toString()));
        if (maxSeconds > 0) {
            command.addAll(List.of("-t", String.valueOf(Math.ceil(maxSeconds) + 1)));
        }
        command.addAll(List.of(
                "-vn",                      // drop cover art, some mp3 files carry it as a video stream
                "-map_metadata", "-1",
                "-ac", mode == AudioMode.MONO ? "1" : "2",
                "-ar", "44100",
                "-c:a", "libvorbis",
                "-q:a", "4",
                output.toAbsolutePath().toString()));

        try {
            run(command, CONVERSION_TIMEOUT, outputDir);
            double duration = probeDuration(current, output, outputDir);
            return new ConvertedAudio(output, duration);
        } catch (AudioConversionException e) {
            deleteQuietly(output);
            throw e;
        }
    }

    private double probeDuration(Tools current, Path file, Path workDir) throws AudioConversionException {
        String output = run(List.of(
                current.ffprobe(), "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1",
                file.toAbsolutePath().toString()), PROBE_TIMEOUT, workDir);
        try {
            return Double.parseDouble(output.strip());
        } catch (NumberFormatException e) {
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, "Unreadable duration: " + shorten(output));
        }
    }

    /** Runs a tool and returns what it printed. Output goes to a file so a chatty tool can never block. */
    private static String run(List<String> command, Duration timeout, Path workDir) throws AudioConversionException {
        Path log;
        try {
            log = Files.createTempFile(workDir, "tool-", ".log");
        } catch (IOException e) {
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, "Cannot write in " + workDir, e);
        }
        try {
            Process process;
            try {
                process = new ProcessBuilder(command)
                        .redirectErrorStream(true)
                        .redirectOutput(log.toFile())
                        .start();
            } catch (IOException e) {
                throw new AudioConversionException(AudioConversionException.Reason.TOOL_NOT_FOUND, command.getFirst(), e);
            }

            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new AudioConversionException(AudioConversionException.Reason.TIMEOUT, command.getFirst());
            }
            String output = Files.readString(log, StandardCharsets.UTF_8);
            if (process.exitValue() != 0) {
                throw new AudioConversionException(AudioConversionException.Reason.FAILED, shorten(output));
            }
            return output;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, "Interrupted", e);
        } catch (IOException e) {
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, e.getMessage(), e);
        } finally {
            deleteQuietly(log);
        }
    }

    private static String shorten(String text) {
        String oneLine = text.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= MAX_ERROR_LENGTH ? oneLine : oneLine.substring(0, MAX_ERROR_LENGTH) + "…";
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // temp/ is emptied at the next startup anyway
        }
    }
}
