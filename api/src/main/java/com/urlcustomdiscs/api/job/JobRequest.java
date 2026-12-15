package com.urlcustomdiscs.api.job;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.api.http.ApiException;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.DiscNames;
import com.urlcustomdiscs.jukebox.SlotKeys;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * What a plugin asks for: the complete list of discs its packs must contain, plus the new audio of
 * at most one of them. Discs without new audio keep the audio already in the server's current pack.
 *
 * <pre>{@code
 * {
 *   "discs":   [ { "id": "no_surprises", "name": "No Surprises", "slot": 3, "mode": "stereo" }, ... ],
 *   "audio":   { "disc": "no_surprises", "mode": "stereo", "upload": "<id from POST /v3/uploads>" },
 *           or { "disc": "no_surprises", "mode": "mono", "url": "https://example.com/song.mp3" },
 *           or absent (rename, delete, Bedrock switched on or off)
 *   "bedrock": true,
 *   "legacy":  true      (optional: the server runs Minecraft 1.21 to 1.21.3, see JavaPackBuilder)
 * }
 * }</pre>
 */
public record JobRequest(List<DiscEntry> discs, Optional<Audio> audio, boolean bedrock, boolean legacy) {

    /** {@code mode}: only used by the Bedrock pack (stereo plays without 3D); "mono" when absent. */
    public record DiscEntry(String id, String name, int slot, AudioMode mode) {
    }

    /** Exactly one of {@code uploadId} and {@code url} is set. */
    public record Audio(String discId, AudioMode mode, String uploadId, String url) {
    }

    private static final int MAX_URL_LENGTH = 2048;

    /** Checks everything that does not depend on the plan. */
    public static JobRequest parse(JsonObject json) throws ApiException {
        JsonArray array = array(json, "discs");
        List<DiscEntry> discs = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        Set<Integer> slots = new HashSet<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                throw invalid("every entry of \"discs\" must be an object");
            }
            JsonObject disc = element.getAsJsonObject();
            String id = string(disc, "id");
            String name = string(disc, "name");
            int slot = integer(disc, "slot");
            if (!DiscNames.isValidId(id)) {
                throw invalid("invalid disc id \"" + id + "\"");
            }
            if (!DiscNames.clean(name).map(name::equals).orElse(false)) {
                throw invalid("invalid name for disc \"" + id + "\"");
            }
            if (!SlotKeys.isValid(slot)) {
                throw invalid("invalid slot " + slot + " for disc \"" + id + "\"");
            }
            if (!ids.add(id) || !slots.add(slot)) {
                throw invalid("two discs share the id \"" + id + "\" or the slot " + slot);
            }
            AudioMode mode = disc.has("mode") ? mode(disc) : AudioMode.MONO;
            discs.add(new DiscEntry(id, name, slot, mode));
        }

        Optional<Audio> audio = Optional.empty();
        if (json.has("audio") && !json.get("audio").isJsonNull()) {
            if (!json.get("audio").isJsonObject()) {
                throw invalid("\"audio\" must be an object");
            }
            audio = Optional.of(parseAudio(json.getAsJsonObject("audio"), ids));
        }

        boolean bedrock = json.has("bedrock") && json.get("bedrock").isJsonPrimitive() && json.get("bedrock").getAsBoolean();
        boolean legacy = json.has("legacy") && json.get("legacy").isJsonPrimitive() && json.get("legacy").getAsBoolean();
        return new JobRequest(List.copyOf(discs), audio, bedrock, legacy);
    }

    private static Audio parseAudio(JsonObject audio, Set<String> ids) throws ApiException {
        String discId = string(audio, "disc");
        if (!ids.contains(discId)) {
            throw invalid("the audio is for \"" + discId + "\", which is not in \"discs\"");
        }
        AudioMode mode = mode(audio);
        String upload = audio.has("upload") ? string(audio, "upload") : null;
        String url = audio.has("url") ? string(audio, "url") : null;
        if ((upload == null) == (url == null)) {
            throw invalid("the audio needs either \"upload\" or \"url\"");
        }
        if (url != null && url.length() > MAX_URL_LENGTH) {
            throw invalid("the link is too long");
        }
        return new Audio(discId, mode, upload, url);
    }

    private static AudioMode mode(JsonObject json) throws ApiException {
        try {
            return AudioMode.valueOf(string(json, "mode").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("\"mode\" must be \"mono\" or \"stereo\"");
        }
    }

    private static JsonArray array(JsonObject json, String name) throws ApiException {
        JsonElement element = json.get(name);
        if (element == null || !element.isJsonArray()) {
            throw invalid("\"" + name + "\" must be an array");
        }
        return element.getAsJsonArray();
    }

    private static String string(JsonObject json, String name) throws ApiException {
        JsonElement element = json.get(name);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw invalid("\"" + name + "\" must be a string");
        }
        return element.getAsString();
    }

    private static int integer(JsonObject json, String name) throws ApiException {
        JsonElement element = json.get(name);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw invalid("\"" + name + "\" must be a number");
        }
        double value = element.getAsDouble();
        if (value != Math.rint(value) || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw invalid("\"" + name + "\" must be a whole number");
        }
        return (int) value;
    }

    private static ApiException invalid(String reason) {
        return new ApiException(400, "INVALID_REQUEST", "Invalid request: " + reason + ".");
    }
}
