package com.urlcustomdiscs.remote;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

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
import java.util.function.Supplier;

/** HTTP calls to the URLCustomDiscs API (protocol v3, see api/README.md). Blocking: call off the main thread. */
public final class ApiClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration UPLOAD_TIMEOUT = Duration.ofMinutes(5);

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Supplier<String> baseUrl;
    private final String userAgent;

    public ApiClient(Supplier<String> baseUrl, String pluginVersion) {
        this.baseUrl = baseUrl;
        this.userAgent = "URLCustomDiscs/" + pluginVersion;
    }

    /** Registers this server. The answer holds the token, given only once. */
    public JsonObject register() throws ApiError {
        return send(request("/v3/servers", null).POST(HttpRequest.BodyPublishers.noBody()).build());
    }

    public JsonObject me(String token) throws ApiError {
        return send(request("/v3/servers/me", token).GET().build());
    }

    /** Moves this server's Ko-fi memberships to the server of {@code linkCode}. */
    public JsonObject movePremium(String token, String linkCode) throws ApiError {
        JsonObject body = new JsonObject();
        body.addProperty("linkCode", linkCode);
        return send(request("/v3/servers/me/move-premium", token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build());
    }

    /** Links a new, not yet linked Ko-fi membership (paid with {@code email}) to this server. */
    public JsonObject linkKofi(String token, String email) throws ApiError {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        return send(request("/v3/servers/me/link-kofi", token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build());
    }

    /** Sends an audio file; returns the upload id to put in a job. */
    public String upload(String token, Path file) throws ApiError {
        HttpRequest.BodyPublisher body;
        try {
            body = HttpRequest.BodyPublishers.ofFile(file);
        } catch (IOException e) {
            throw new ApiError("LOCAL_FILE", "Cannot read " + file.getFileName() + ": " + e.getMessage(), null);
        }
        HttpRequest request = request("/v3/uploads", token)
                .timeout(UPLOAD_TIMEOUT)
                .header("Content-Type", "application/octet-stream")
                .POST(body)
                .build();
        return send(request).get("upload").getAsString();
    }

    public JsonObject submitJob(String token, JsonObject job) throws ApiError {
        return send(request("/v3/jobs", token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(job.toString(), StandardCharsets.UTF_8))
                .build());
    }

    public JsonObject job(String token, String id) throws ApiError {
        return send(request("/v3/jobs/" + id, token).GET().build());
    }

    /** Downloads a pack from its public address (Bedrock: Geyser needs the file). */
    public void download(String url, Path target) throws ApiError {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(UPLOAD_TIMEOUT)
                .header("User-Agent", userAgent)
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body()) {
                if (response.statusCode() / 100 != 2) {
                    throw ApiError.unreachable("HTTP " + response.statusCode() + " for " + url);
                }
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw ApiError.unreachable(describe(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiError.unreachable("interrupted");
        }
    }

    private HttpRequest.Builder request(String path, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl.get() + path))
                .timeout(TIMEOUT)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    private JsonObject send(HttpRequest request) throws ApiError {
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException e) {
            throw ApiError.unreachable(describe(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiError.unreachable("interrupted");
        }
        JsonObject body;
        try {
            JsonElement parsed = response.body().isBlank() ? new JsonObject() : JsonParser.parseString(response.body());
            body = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (JsonParseException e) {
            throw ApiError.unreachable("unexpected answer (HTTP " + response.statusCode() + "), is api.url right?");
        }
        if (response.statusCode() / 100 != 2) {
            if (body.has("error") && body.get("error").isJsonObject()) {
                JsonObject error = body.getAsJsonObject("error");
                throw new ApiError(text(error, "code"), text(error, "message"),
                        error.has("details") && error.get("details").isJsonObject() ? error.getAsJsonObject("details") : null);
            }
            throw ApiError.unreachable("HTTP " + response.statusCode() + ", is api.url right?");
        }
        return body;
    }

    private static String text(JsonObject json, String name) {
        return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsString() : "";
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }
}
