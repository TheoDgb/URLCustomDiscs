package com.urlcustomdiscs.remote;

import com.google.gson.JsonObject;

/**
 * An error from the URLCustomDiscs API ({@code {"error": {"code", "message", "details"}}}), or
 * {@link #UNREACHABLE} when no answer came back.
 */
public final class ApiError extends Exception {

    public static final String UNREACHABLE = "UNREACHABLE";

    private final String code;
    private final JsonObject details;

    public ApiError(String code, String message, JsonObject details) {
        super(message);
        this.code = code;
        this.details = details == null ? new JsonObject() : details;
    }

    public static ApiError unreachable(String reason) {
        return new ApiError(UNREACHABLE, reason, null);
    }

    public String code() {
        return code;
    }

    /** A number from the details (e.g. maxDiscs), or -1. */
    public long detail(String name) {
        return details.has(name) && details.get(name).isJsonPrimitive() && details.get(name).getAsJsonPrimitive().isNumber()
                ? details.get(name).getAsLong() : -1;
    }

    public String detailText(String name) {
        return details.has(name) && details.get(name).isJsonPrimitive() ? details.get(name).getAsString() : "";
    }
}
