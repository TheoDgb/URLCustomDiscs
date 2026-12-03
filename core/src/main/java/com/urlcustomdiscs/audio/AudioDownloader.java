package com.urlcustomdiscs.audio;

import com.urlcustomdiscs.tool.ProcessRunner;
import com.urlcustomdiscs.tool.Tool;
import com.urlcustomdiscs.tool.ToolManager;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Gets the audio behind a URL into temp/: a direct link to an .mp3 / .ogg / .wav file is downloaded
 * as is, anything else (YouTube, SoundCloud...) goes through yt-dlp. Blocking: never on the main thread.
 */
public final class AudioDownloader {

    private static final List<String> AUDIO_EXTENSIONS = List.of(".mp3", ".ogg", ".wav", ".flac");
    private static final Duration DIRECT_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration YT_DLP_TIMEOUT = Duration.ofMinutes(15);

    private final ToolManager tools;
    private final Path tempDir;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    public AudioDownloader(ToolManager tools, Path tempDir) {
        this.tools = tools;
        this.tempDir = tempDir;
    }

    /** http(s) URL whose path ends with a supported audio extension. */
    public static boolean isDirectAudioUrl(URI url) {
        return extension(url).isPresent();
    }

    public Path download(URI url) throws AudioConversionException {
        try {
            Files.createDirectories(tempDir);
            return isDirectAudioUrl(url) ? downloadDirect(url) : downloadWithYtDlp(url);
        } catch (IOException e) {
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, "Interrupted", e);
        }
    }

    private Path downloadDirect(URI url) throws IOException, InterruptedException, AudioConversionException {
        Path file = tempDir.resolve("download-" + UUID.randomUUID() + extension(url).orElseThrow());
        HttpRequest request = HttpRequest.newBuilder(url).timeout(DIRECT_TIMEOUT).build();
        HttpResponse<Path> response = http.send(request, HttpResponse.BodyHandlers.ofFile(file));
        String contentType = response.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
        if (response.statusCode() != 200 || contentType.startsWith("text/html") || Files.size(file) == 0) {
            Files.deleteIfExists(file);
            throw new AudioConversionException(AudioConversionException.Reason.FAILED,
                    response.statusCode() != 200
                            ? "the server answered HTTP " + response.statusCode()
                            : "the link does not lead to an audio file");
        }
        return file;
    }

    private Path downloadWithYtDlp(URI url) throws IOException, InterruptedException, AudioConversionException {
        String ytDlp = tools.command(Tool.YT_DLP).orElseThrow(() ->
                new AudioConversionException(AudioConversionException.Reason.TOOL_NOT_FOUND, Tool.YT_DLP.id()));
        String prefix = "download-" + UUID.randomUUID();

        List<String> command = new ArrayList<>(List.of(
                ytDlp, "--no-playlist", "--no-progress",
                "-f", "bestaudio/best",
                "-o", tempDir.resolve(prefix + ".%(ext)s").toAbsolutePath().toString()));
        tools.command(Tool.FFMPEG).ifPresent(ffmpeg -> command.addAll(List.of("--ffmpeg-location", ffmpeg)));
        // YouTube needs a JavaScript runtime: point yt-dlp to ours.
        tools.command(Tool.DENO).ifPresent(deno -> command.addAll(List.of("--js-runtimes", "deno:" + deno)));
        command.add(url.toString());

        ProcessRunner.Result result;
        try {
            result = ProcessRunner.run(command, YT_DLP_TIMEOUT, tempDir);
        } catch (ProcessRunner.NotFoundException e) {
            throw new AudioConversionException(AudioConversionException.Reason.TOOL_NOT_FOUND, Tool.YT_DLP.id(), e);
        } catch (ProcessRunner.TimeoutException e) {
            throw new AudioConversionException(AudioConversionException.Reason.TIMEOUT, Tool.YT_DLP.id(), e);
        }

        Optional<Path> file = findOutput(prefix);
        if (!result.succeeded() || file.isEmpty()) {
            file.ifPresent(path -> path.toFile().delete());
            throw new AudioConversionException(AudioConversionException.Reason.FAILED, errorLine(result.output()));
        }
        return file.get();
    }

    private Optional<Path> findOutput(String prefix) throws IOException {
        try (Stream<Path> files = Files.list(tempDir)) {
            return files.filter(path -> path.getFileName().toString().startsWith(prefix + "."))
                    .filter(path -> !path.getFileName().toString().endsWith(".part"))
                    .findFirst();
        }
    }

    /** yt-dlp's own "ERROR: ..." line is the most useful part of its output. */
    private static String errorLine(String output) {
        return output.lines()
                .filter(line -> line.startsWith("ERROR:"))
                .reduce((first, second) -> second)
                .map(line -> ProcessRunner.shorten(line.substring("ERROR:".length()), 200))
                .orElseGet(() -> ProcessRunner.shorten(output, 200));
    }

    private static Optional<String> extension(URI url) {
        String path = url.getPath() == null ? "" : url.getPath().toLowerCase(Locale.ROOT);
        return AUDIO_EXTENSIONS.stream().filter(path::endsWith).findFirst();
    }
}
