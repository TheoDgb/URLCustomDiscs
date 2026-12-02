package com.urlcustomdiscs.remote;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * data/api.json: the token of this server on the API, and what the API's packs were last made from.
 * The token is a secret: whoever has it can change this server's discs on the API.
 *
 * @param token        empty before registration.
 * @param apiUrl       API the token belongs to: another api.url means another registration.
 * @param syncedState  {@link ApiSync#stateHash} of the last successful job, to skip useless jobs at startup.
 */
public record ApiState(String token, String apiUrl, String syncedState) {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final ApiState EMPTY = new ApiState("", "", "");

    public static ApiState load(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return EMPTY;
        }
        try {
            ApiState state = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), ApiState.class);
            return state == null ? EMPTY : new ApiState(orEmpty(state.token), orEmpty(state.apiUrl), orEmpty(state.syncedState));
        } catch (JsonParseException e) {
            throw new IOException(file + " is not valid JSON: " + e.getMessage(), e);
        }
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, GSON.toJson(this), StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public ApiState withSyncedState(String state) {
        return new ApiState(token, apiUrl, state);
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
