package com.urlcustomdiscs.tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs an external program and collects what it prints. Output goes to a file, so a chatty
 * program can never block on a full pipe. Blocking: never call it on the main thread.
 */
public final class ProcessRunner {

    /** @param output stdout and stderr together. */
    public record Result(int exitCode, String output) {
        public boolean succeeded() {
            return exitCode == 0;
        }
    }

    /** The program could not be started at all (not installed, wrong path). */
    public static final class NotFoundException extends IOException {
        public NotFoundException(String program, Throwable cause) {
            super(program, cause);
        }
    }

    public static final class TimeoutException extends IOException {
        public TimeoutException(String program) {
            super(program);
        }
    }

    private ProcessRunner() {
    }

    public static Result run(List<String> command, Duration timeout, Path workDir) throws IOException, InterruptedException {
        Files.createDirectories(workDir);
        Path log = Files.createTempFile(workDir, "process-", ".log");
        try {
            Process process;
            try {
                process = new ProcessBuilder(command)
                        .directory(workDir.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(log.toFile())
                        .start();
            } catch (IOException e) {
                throw new NotFoundException(command.getFirst(), e);
            }
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new TimeoutException(command.getFirst());
            }
            return new Result(process.exitValue(), Files.readString(log, StandardCharsets.UTF_8));
        } finally {
            Files.deleteIfExists(log);
        }
    }

    /** One line, at most {@code max} characters: for messages and logs. */
    public static String shorten(String text, int max) {
        String oneLine = text.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max) + "…";
    }
}
