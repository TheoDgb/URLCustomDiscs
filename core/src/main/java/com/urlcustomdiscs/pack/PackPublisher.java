package com.urlcustomdiscs.pack;

import org.slf4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * After each build (on the pack thread): copies the pack where it must go (export, copy, PHP upload),
 * then hands the published pack to {@code onPublished} so it can be sent to players.
 */
public final class PackPublisher implements PackService.BuildListener {

    /** The resource-pack options of config.yml, read again at each build. */
    public record Settings(String exportPath, String copyPath, String copyPublicUrl,
                           String phpUploadUrl, String phpPublicUrl, String phpToken) {
    }

    private static final Duration UPLOAD_TIMEOUT = Duration.ofMinutes(5);

    private final Supplier<Settings> config;
    private final PackHosting hosting;
    private final Consumer<PublishedPack> onPublished;
    private final Logger logger;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    /** {@code hosting} is fixed at startup (changing it needs a restart); the other options are read live. */
    public PackPublisher(Supplier<Settings> config, PackHosting hosting, Consumer<PublishedPack> onPublished, Logger logger) {
        this.config = config;
        this.hosting = hosting;
        this.onPublished = onPublished;
        this.logger = logger;
    }

    @Override
    public void onBuilt(PackBuild build) {
        Settings settings = config.get();

        if (!settings.exportPath().isEmpty()) {
            try {
                copy(build.file(), Path.of(settings.exportPath()));
            } catch (IOException e) {
                logger.error("Could not export the pack to {}", settings.exportPath(), e);
            }
        }

        try {
            String publicUrl = switch (hosting) {
                // API: never here, the API publishes its own packs.
                case HTTP_SERVER, NONE, API -> null;
                case COPY -> {
                    require(settings.copyPath(), "resource-pack.copy.path");
                    require(settings.copyPublicUrl(), "resource-pack.copy.public-url");
                    copy(build.file(), Path.of(settings.copyPath()));
                    yield settings.copyPublicUrl();
                }
                case PHP_UPLOAD -> {
                    require(settings.phpUploadUrl(), "resource-pack.php-upload.url");
                    require(settings.phpPublicUrl(), "resource-pack.php-upload.public-url");
                    upload(build, settings.phpUploadUrl(), settings.phpToken());
                    yield settings.phpPublicUrl();
                }
            };
            onPublished.accept(new PublishedPack(build.sha1(), hosting, publicUrl));
        } catch (IOException e) {
            logger.error("Could not publish the resource pack ({}): {}", hosting.configName(), e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void upload(PackBuild build, String url, String token) throws IOException, InterruptedException {
        String boundary = "URLCustomDiscs" + UUID.randomUUID().toString().replace("-", "");
        byte[] head = ("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"token\"\r\n\r\n"
                + token + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"URLCustomDiscs.zip\"\r\n"
                + "Content-Type: application/zip\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(UPLOAD_TIMEOUT)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.concat(
                        HttpRequest.BodyPublishers.ofByteArray(head),
                        HttpRequest.BodyPublishers.ofFile(build.file()),
                        HttpRequest.BodyPublishers.ofByteArray(tail)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            String body = response.body().strip();
            throw new IOException("upload refused, HTTP " + response.statusCode()
                    + (body.isEmpty() ? "" : ": " + body.substring(0, Math.min(200, body.length()))));
        }
        logger.info("Resource pack uploaded to {}", url);
    }

    private static void copy(Path from, Path to) throws IOException {
        Path parent = to.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = to.resolveSibling(to.getFileName() + ".tmp");
        Files.copy(from, temp, StandardCopyOption.REPLACE_EXISTING);
        try {
            Files.move(temp, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void require(String value, String option) throws IOException {
        if (value == null || value.isBlank()) {
            throw new IOException(option + " is empty in config.yml");
        }
    }
}
