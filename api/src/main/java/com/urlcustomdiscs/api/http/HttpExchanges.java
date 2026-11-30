package com.urlcustomdiscs.api.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Small helpers around the JDK's HttpExchange: JSON in and out, size-limited bodies, client address. */
final class HttpExchanges {

    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final int MAX_JSON_BYTES = 256 * 1024;

    private HttpExchanges() {
    }

    static void sendJson(HttpExchange exchange, int status, JsonElement body) throws IOException {
        byte[] bytes = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    static void sendError(HttpExchange exchange, ApiException error) throws IOException {
        JsonObject body = new JsonObject();
        body.add("error", errorJson(error));
        if (error.status() == 429 || error.status() == 503) {
            exchange.getResponseHeaders().set("Retry-After", "30");
        }
        sendJson(exchange, error.status(), body);
    }

    static JsonObject errorJson(ApiException error) {
        JsonObject json = new JsonObject();
        json.addProperty("code", error.code());
        json.addProperty("message", error.getMessage());
        json.add("details", GSON.toJsonTree(error.details()));
        return json;
    }

    /** The body as text, at most 256 KB. */
    static String readText(HttpExchange exchange) throws IOException, ApiException {
        try (InputStream in = exchange.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copyLimited(in, out, MAX_JSON_BYTES);
            return out.toString(StandardCharsets.UTF_8);
        } catch (LimitExceeded e) {
            throw new ApiException(413, "INVALID_REQUEST", "Request body too large.");
        }
    }

    static JsonObject readJson(HttpExchange exchange) throws IOException, ApiException {
        String text = readText(exchange);
        try {
            JsonElement json = JsonParser.parseString(text);
            if (!json.isJsonObject()) {
                throw new ApiException(400, "INVALID_REQUEST", "The body must be a JSON object.");
            }
            return json.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new ApiException(400, "INVALID_REQUEST", "The body is not valid JSON.");
        }
    }

    /** Writes the body into {@code target}; refuses it if it is (or announces to be) larger than {@code maxBytes}. */
    static void readBodyToFile(HttpExchange exchange, Path target, long maxBytes, ApiException tooLarge) throws IOException, ApiException {
        String length = exchange.getRequestHeaders().getFirst("Content-Length");
        if (length != null) {
            try {
                if (Long.parseLong(length.strip()) > maxBytes) {
                    throw tooLarge;
                }
            } catch (NumberFormatException e) {
                throw new ApiException(400, "INVALID_REQUEST", "Invalid Content-Length.");
            }
        }
        long written;
        try (InputStream in = exchange.getRequestBody(); OutputStream out = Files.newOutputStream(target)) {
            written = copyLimited(in, out, maxBytes);
        } catch (LimitExceeded e) {
            throw tooLarge;
        }
        if (written == 0) {
            throw new ApiException(400, "INVALID_REQUEST", "The file is empty.");
        }
    }

    /** "Bearer &lt;token&gt;" → token, or null. */
    static String bearerToken(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = header.substring(7).strip();
        return token.isEmpty() ? null : token;
    }

    /**
     * The client's address. Behind a trusted reverse proxy, the last X-Forwarded-For entry is the one the
     * proxy itself added; earlier entries come from the client and could be fake.
     */
    static String clientAddress(HttpExchange exchange, boolean trustForwardedFor) {
        if (trustForwardedFor) {
            List<String> values = exchange.getRequestHeaders().get("X-Forwarded-For");
            if (values != null && !values.isEmpty()) {
                String[] parts = values.getLast().split(",");
                String last = parts[parts.length - 1].strip();
                if (!last.isEmpty()) {
                    return last;
                }
            }
        }
        InetSocketAddress remote = exchange.getRemoteAddress();
        return remote.getAddress() == null ? remote.getHostString() : remote.getAddress().getHostAddress();
    }

    private static final class LimitExceeded extends IOException {
        LimitExceeded() {
            super("limit exceeded");
        }
    }

    private static long copyLimited(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new LimitExceeded();
            }
            out.write(buffer, 0, read);
        }
        return total;
    }
}
