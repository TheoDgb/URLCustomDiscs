package com.urlcustomdiscs.api.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads config.json. A missing file is created with the defaults; options missing from an existing file
 * are added with their default value, so a new version never runs with a half-filled config.
 */
public final class ConfigLoader {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private ConfigLoader() {
    }

    public static ApiConfig defaults() {
        Map<String, ApiConfig.Plan> plans = new LinkedHashMap<>();
        plans.put(ApiConfig.FREE_PLAN, new ApiConfig.Plan(10, 12, 300, 80, 0));
        plans.put(ApiConfig.PREMIUM_PLAN, new ApiConfig.Plan(50, 25, 600, 200, 10));
        return new ApiConfig(
                new ApiConfig.Http("0.0.0.0", 8080, false),
                new ApiConfig.Storage("local", "v3/",
                        new ApiConfig.Storage.Local("storage", "http://localhost:8080"),
                        new ApiConfig.Storage.R2("", "", "", "", "")),
                new ApiConfig.Queue(2, 50),
                new ApiConfig.Limits(9 * 1024, 6, 3, 90, 10, 60),
                plans,
                new ApiConfig.Tools("auto", "auto", true),
                new ApiConfig.Kofi(false, "", "", Map.of("Premium", ApiConfig.PREMIUM_PLAN), 31),
                new ApiConfig.Admin(""));
    }

    public static ApiConfig load(Path file) throws IOException {
        JsonObject merged = GSON.toJsonTree(defaults()).getAsJsonObject();
        boolean complete = false;
        if (Files.isRegularFile(file)) {
            JsonObject existing;
            try {
                existing = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (JsonParseException | IllegalStateException e) {
                throw new IOException(file + " is not valid JSON: " + e.getMessage(), e);
            }
            complete = !addMissing(existing, merged);
            merged = existing;
        }
        if (!complete) {
            Files.writeString(file, GSON.toJson(merged) + "\n", StandardCharsets.UTF_8);
        }
        ApiConfig config = GSON.fromJson(merged, ApiConfig.class);
        validate(config);
        return config;
    }

    /**
     * Copies into {@code target} the options of {@code defaults} it does not have, plans and Ko-fi tiers
     * included (one added by a new version appears; edit it rather than delete it). Returns true if something was added.
     */
    private static boolean addMissing(JsonObject target, JsonObject defaults) {
        boolean added = false;
        for (Map.Entry<String, JsonElement> entry : defaults.entrySet()) {
            JsonElement current = target.get(entry.getKey());
            if (current == null) {
                target.add(entry.getKey(), entry.getValue());
                added = true;
            } else if (current.isJsonObject() && entry.getValue().isJsonObject() && !entry.getKey().equals("tiers")) {
                added |= addMissing(current.getAsJsonObject(), entry.getValue().getAsJsonObject());
            }
        }
        return added;
    }

    private static void validate(ApiConfig config) throws IOException {
        if (config.plans() == null || !config.plans().containsKey(ApiConfig.FREE_PLAN)) {
            throw new IOException("config.json: the \"free\" plan is required (every new server starts on it). Plans found: "
                    + (config.plans() == null ? "none" : config.plans().keySet()));
        }
        for (String plan : config.kofi().tiers().values()) {
            if (!config.plans().containsKey(plan)) {
                throw new IOException("config.json: kofi.tiers uses the plan \"" + plan + "\", which is not in plans.");
            }
        }
        if (config.kofi().enabled() && config.kofi().verificationToken().isBlank()) {
            throw new IOException("config.json: kofi.verificationToken is required when kofi.enabled is true.");
        }
        if (config.kofi().daysPerPayment() < 1) {
            throw new IOException("config.json: kofi.daysPerPayment must be at least 1.");
        }
        if (config.queue().workers() < 1) {
            throw new IOException("config.json: queue.workers must be at least 1.");
        }
        String type = config.storage().type();
        if (!type.equals("local") && !type.equals("r2")) {
            throw new IOException("config.json: storage.type must be \"local\" or \"r2\".");
        }
        if (!config.storage().prefix().matches("([a-z0-9_-]+/)*")) {
            throw new IOException("config.json: storage.prefix may only use a-z, 0-9, _ and -, and must end with / (e.g. \"v3/\").");
        }
        if (type.equals("r2")) {
            ApiConfig.Storage.R2 r2 = config.storage().r2();
            if (r2.accountId().isBlank() || r2.accessKeyId().isBlank() || r2.secretAccessKey().isBlank()
                    || r2.bucket().isBlank() || r2.publicUrl().isBlank()) {
                throw new IOException("config.json: storage.r2 needs accountId, accessKeyId, secretAccessKey, bucket and publicUrl.");
            }
        }
    }
}
