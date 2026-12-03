package com.urlcustomdiscs.config;

import java.util.Locale;
import java.util.Optional;

/** Where discs are converted and packs are built. Fixed until the next restart. */
public enum HostingMode {
    /** The URLCustomDiscs API converts the audio and hosts the packs. Direct audio links and files only. */
    API("api"),
    /** Everything runs on this server: FFmpeg, yt-dlp, the pack and its hosting. */
    SELF_HOSTED("self-hosted"),
    /** Mod only: no pack, every player has the mod and receives the audio files from the server. */
    CLIENT("client");

    private final String configName;

    HostingMode(String configName) {
        this.configName = configName;
    }

    public String configName() {
        return configName;
    }

    public static Optional<HostingMode> fromConfig(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        for (HostingMode mode : values()) {
            if (mode.configName.equals(normalized)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
