package com.urlcustomdiscs.bedrock;

import java.util.Locale;

/** bedrock.enabled in config.yml. */
public enum BedrockMode {
    /** Enabled when Geyser or Floodgate is installed on this server. */
    AUTO,
    /** Always build the Bedrock pack, e.g. for a Geyser on a proxy. */
    ON,
    OFF;

    public static BedrockMode fromConfig(String value) {
        if (value == null) {
            return AUTO;
        }
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes" -> ON;
            case "off", "false", "no" -> OFF;
            default -> AUTO;
        };
    }
}
