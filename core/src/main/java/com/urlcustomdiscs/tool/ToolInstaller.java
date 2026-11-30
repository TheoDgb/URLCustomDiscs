package com.urlcustomdiscs.tool;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Downloads, verifies and unpacks one tool into its own folder of bin/. Blocking network and disk work:
 * never call it on the main thread.
 */
public final class ToolInstaller {

    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(15);
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(30);

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    private final HttpClient probe = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    private final boolean windows;

    public ToolInstaller(Platform platform) {
        this.windows = platform.os() == Platform.Os.WINDOWS;
    }

    /**
     * Something that changes with each new build, without downloading it. GitHub "latest" links go
     * through redirects (moved repositories, release tag) to a storage address unique to each uploaded
     * file: that address is the marker. Other sites: the file's ETag or Last-Modified date.
     */
    public String latestMarker(Tool.Download download) throws IOException, InterruptedException {
        URI url = URI.create(download.url());
        for (int hop = 0; hop < 5; hop++) {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .timeout(PROBE_TIMEOUT)
                    .build();
            HttpResponse<Void> response = probe.send(request, HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("location")
                        .orElseThrow(() -> new IOException("Redirect without location for " + download.url()));
                URI next = url.resolve(location);
                if (next.getHost() != null && next.getHost().endsWith("github.com")) {
                    url = next;
                    continue;
                }
                String marker = next.toString();
                int query = marker.indexOf('?');
                return query < 0 ? marker : marker.substring(0, query);
            }
            if (status >= 200 && status < 300) {
                return response.headers().firstValue("etag")
                        .or(() -> response.headers().firstValue("last-modified"))
                        .orElseThrow(() -> new IOException("No version information for " + download.url()));
            }
            throw new IOException("HTTP " + status + " for " + url);
        }
        throw new IOException("Too many redirects for " + download.url());
    }

    /**
     * Installs into {@code toolDir}, replacing what was there only once everything succeeded.
     * Returns the executables found, by name (e.g. "ffmpeg" and "ffprobe").
     */
    public Map<String, Path> install(Tool tool, Tool.Download download, Path toolDir, Path tempDir)
            throws IOException, InterruptedException {
        Files.createDirectories(tempDir);
        String id = tool.id() + "-" + UUID.randomUUID();
        Path archive = tempDir.resolve(id + ".download");
        Path staging = tempDir.resolve(id);
        try {
            downloadTo(download.url(), archive);
            verify(archive, download);

            Files.createDirectories(staging);
            switch (download.type()) {
                case RAW -> Files.copy(archive, staging.resolve(executableName(tool.executables().getFirst())));
                case ZIP -> ArchiveExtractor.unzip(archive, staging);
                case TAR_XZ -> ArchiveExtractor.untarXz(archive, staging);
            }
            locate(tool, staging); // fails before touching the current install if something is missing

            deleteRecursively(toolDir);
            Files.createDirectories(toolDir.getParent());
            Files.move(staging, toolDir, StandardCopyOption.ATOMIC_MOVE);
            return locate(tool, toolDir);
        } finally {
            Files.deleteIfExists(archive);
            deleteRecursively(staging);
        }
    }

    /** Finds every executable of the tool inside {@code dir}; fails if one is missing. */
    public Map<String, Path> locate(Tool tool, Path dir) throws IOException {
        Map<String, Path> found = new HashMap<>();
        if (!Files.isDirectory(dir)) {
            throw new IOException(tool.id() + " is not installed");
        }
        for (String executable : tool.executables()) {
            Path path = find(dir, executable)
                    .orElseThrow(() -> new IOException(executable + " not found in the " + tool.id() + " download"));
            if (!windows && !Files.isExecutable(path) && !path.toFile().setExecutable(true)) {
                throw new IOException("Cannot make " + path + " executable");
            }
            found.put(executable, path);
        }
        return found;
    }

    private Optional<Path> find(Path dir, String executable) throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> matches(path.getFileName().toString(), executable))
                    // The shallowest match: e.g. the tool itself rather than a copy in a sub-folder.
                    .min(Comparator.comparingInt(Path::getNameCount));
        }
    }

    /** "ffmpeg", "ffmpeg.exe", or a platform variant such as "yt-dlp_linux_armv7l". */
    private static boolean matches(String fileName, String executable) {
        String name = fileName.toLowerCase(Locale.ROOT);
        return name.equals(executable) || name.equals(executable + ".exe")
                || (name.startsWith(executable + "_") && !name.contains("."));
    }

    private String executableName(String executable) {
        return windows ? executable + ".exe" : executable;
    }

    private void downloadTo(String url, Path file) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(DOWNLOAD_TIMEOUT).build();
        HttpResponse<Path> response = http.send(request, HttpResponse.BodyHandlers.ofFile(file));
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " downloading " + url);
        }
    }

    /** Compares the file with the hash published next to it. A missing or wrong hash stops the install. */
    private void verify(Path file, Tool.Download download) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(download.checksumUrl())).timeout(PROBE_TIMEOUT).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " downloading the checksum " + download.checksumUrl());
        }
        String expected = expectedHash(response.body(), download.fileName())
                .orElseThrow(() -> new IOException("No checksum for " + download.fileName()));
        String actual = hash(file, download.hash());
        if (!actual.equalsIgnoreCase(expected)) {
            throw new IOException("Checksum mismatch for " + download.fileName() + ": the download is corrupted or was altered");
        }
    }

    /** Lines look like "&lt;hash&gt;  &lt;file name&gt;" (or "*name"); a file with a single hash is accepted as is. */
    static Optional<String> expectedHash(String checksums, String fileName) {
        String[] lines = checksums.strip().split("\\R");
        for (String line : lines) {
            String[] parts = line.strip().split("\\s+");
            if (parts.length >= 2) {
                String name = parts[parts.length - 1].replaceFirst("^\\*", "");
                if (name.equals(fileName) || name.endsWith("/" + fileName)) {
                    return Optional.of(parts[0]);
                }
            }
        }
        if (lines.length == 1) {
            String[] parts = lines[0].strip().split("\\s+");
            if (parts.length >= 1 && parts[0].matches("[0-9a-fA-F]{32,128}")) {
                return Optional.of(parts[0]);
            }
        }
        return Optional.empty();
    }

    private static String hash(Path file, Tool.HashAlgorithm algorithm) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm.javaName());
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm.javaName() + " is always available", e);
        }
    }

    static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> files = Files.walk(path)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        }
    }
}
