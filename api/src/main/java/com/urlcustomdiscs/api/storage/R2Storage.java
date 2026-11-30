package com.urlcustomdiscs.api.storage;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Cloudflare R2 through its S3-compatible API (path-style: https://&lt;account&gt;.r2.cloudflarestorage.com/&lt;bucket&gt;/&lt;key&gt;).
 * Players download from the bucket's public address, which Cloudflare serves without egress fees.
 */
public final class R2Storage implements PackStorage {

    private static final Duration TIMEOUT = Duration.ofMinutes(5);
    /** Keys change with the content, so an object never changes: caches can keep it forever. */
    private static final String CACHE_CONTROL = "public, max-age=31536000, immutable";

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final SigV4 signer;
    private final String host;
    private final String bucket;
    private final String publicUrl;

    public R2Storage(String accountId, String accessKeyId, String secretAccessKey, String bucket, String publicUrl) {
        this.signer = new SigV4(accessKeyId, secretAccessKey, "auto", "s3");
        this.host = accountId + ".r2.cloudflarestorage.com";
        this.bucket = bucket;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @Override
    public void upload(String key, Path file, String contentType) throws IOException {
        Map<String, String> signed = signer.sign("PUT", host, path(key), "", Map.of(), SigV4.UNSIGNED_PAYLOAD, Instant.now());
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(key))
                .timeout(TIMEOUT)
                .header("Content-Type", contentType)
                .header("Cache-Control", CACHE_CONTROL)
                .PUT(HttpRequest.BodyPublishers.ofFile(file));
        signed.forEach(request::header);
        HttpResponse<String> response = send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("R2 upload of " + key + " failed: HTTP " + response.statusCode() + " " + shorten(response.body()));
        }
    }

    @Override
    public boolean download(String key, Path target) throws IOException {
        Map<String, String> signed = signer.sign("GET", host, path(key), "", Map.of(), SigV4.EMPTY_PAYLOAD, Instant.now());
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(key)).timeout(TIMEOUT).GET();
        signed.forEach(request::header);
        HttpResponse<InputStream> response = send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() == 404) {
                return false;
            }
            if (response.statusCode() / 100 != 2) {
                throw new IOException("R2 download of " + key + " failed: HTTP " + response.statusCode()
                        + " " + shorten(new String(body.readNBytes(1000), StandardCharsets.UTF_8)));
            }
            Files.copy(body, target, StandardCopyOption.REPLACE_EXISTING);
            return true;
        }
    }

    @Override
    public void delete(String key) throws IOException {
        Map<String, String> signed = signer.sign("DELETE", host, path(key), "", Map.of(), SigV4.EMPTY_PAYLOAD, Instant.now());
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(key)).timeout(TIMEOUT).DELETE();
        signed.forEach(request::header);
        HttpResponse<String> response = send(request.build(), HttpResponse.BodyHandlers.ofString());
        // S3 answers 204 even when the object did not exist.
        if (response.statusCode() / 100 != 2 && response.statusCode() != 404) {
            throw new IOException("R2 delete of " + key + " failed: HTTP " + response.statusCode() + " " + shorten(response.body()));
        }
    }

    @Override
    public String publicUrl(String key) {
        return publicUrl + "/" + key;
    }

    /** Keys only use [a-z0-9/._-] (see PackJob), so they need no encoding. */
    private String path(String key) {
        return "/" + bucket + "/" + key;
    }

    private URI uri(String key) {
        return URI.create("https://" + host + path(key));
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) throws IOException {
        try {
            return client.send(request, handler);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    private static String shorten(String text) {
        String oneLine = text.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= 300 ? oneLine : oneLine.substring(0, 300) + "…";
    }
}
