package com.urlcustomdiscs.api.http;

import java.util.Map;

/**
 * An error the client is told about: HTTP status, stable code the plugin turns into a message
 * (e.g. DISC_LIMIT), English text for logs, and optional details (e.g. the limit that was hit).
 */
public final class ApiException extends Exception {

    private final int status;
    private final String code;
    private final Map<String, Object> details;

    public ApiException(int status, String code, String message) {
        this(status, code, message, Map.of());
    }

    public ApiException(int status, String code, String message, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = Map.copyOf(details);
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Map<String, Object> details() {
        return details;
    }

    public static ApiException internal() {
        return new ApiException(500, "INTERNAL", "Internal error, try again later.");
    }
}
