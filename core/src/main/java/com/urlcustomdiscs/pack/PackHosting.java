package com.urlcustomdiscs.pack;

import java.util.Locale;
import java.util.Optional;

/** How Java players download the resource pack. */
public enum PackHosting {
    /** Served by the HTTP server built into the plugin. */
    HTTP_SERVER("http-server"),
    /** Uploaded to a PHP script on a web server. */
    PHP_UPLOAD("php-upload"),
    /** Copied to a file served by a web server on the same machine. */
    COPY("copy"),
    /** Not sent to players: the admin distributes or merges the pack himself. */
    NONE("none"),
    /** API mode: hosted by the URLCustomDiscs API. Set by {@code mode: api}, not by resource-pack.hosting. */
    API(null);

    private final String configName;

    PackHosting(String configName) {
        this.configName = configName;
    }

    public String configName() {
        return configName;
    }

    public static Optional<PackHosting> fromConfig(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        for (PackHosting hosting : values()) {
            if (normalized.equals(hosting.configName)) {
                return Optional.of(hosting);
            }
        }
        return Optional.empty();
    }
}
