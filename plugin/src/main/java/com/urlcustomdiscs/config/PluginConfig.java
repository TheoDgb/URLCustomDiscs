package com.urlcustomdiscs.config;

import com.urlcustomdiscs.bedrock.BedrockMode;
import com.urlcustomdiscs.pack.PackHosting;
import com.urlcustomdiscs.tool.ToolManager;

/**
 * Typed, immutable view of config.yml.
 * Add a field here (and its default in config.yml) for every new option,
 * so the rest of the code never reads raw YAML paths.
 *
 * @param mode             API (default) or self-hosted.
 * @param apiUrl           address of the URLCustomDiscs API, without a trailing slash.
 * @param debug            print extra information to the console.
 * @param ownershipEnabled record the creator of each disc; changing someone else's disc then
 *                         needs urlcustomdiscs.overwrite.others.
 * @param giveToCreator    give a newly created disc to the player who created it.
 * @param tools            "auto" or a command / path for each tool, and automatic updates.
 * @param resourcePack     how the Java resource pack reaches the players.
 * @param bedrock          Bedrock players through Geyser.
 */
public record PluginConfig(
        HostingMode mode,
        String apiUrl,
        boolean debug,
        boolean ownershipEnabled,
        boolean giveToCreator,
        ToolManager.Settings tools,
        ResourcePack resourcePack,
        Bedrock bedrock
) {

    /**
     * @param mode         auto, on or off.
     * @param exportPath   folder receiving the Bedrock pack and the Geyser mapping, empty = disabled.
     * @param reloadPrompt offer Bedrock players a quick reconnection when new discs arrive.
     */
    public record Bedrock(BedrockMode mode, String exportPath, boolean reloadPrompt) {
    }

    /**
     * @param required          players who decline the pack are disconnected.
     * @param hosting           how Java players download it.
     * @param httpPort          port of the built-in HTTP server.
     * @param httpPublicUrl     base URL players use to reach the built-in server; empty = the address
     *                          each player used to join, with {@code httpPort}.
     * @param phpUploadUrl      upload script URL.
     * @param phpToken          secret shared with the upload script.
     * @param phpPublicUrl      URL players download the uploaded pack from.
     * @param copyPath          file the pack is copied to (e.g. inside a web server's folder).
     * @param copyPublicUrl     URL players download the copied pack from.
     * @param exportPath        extra copy of every new pack, empty = disabled.
     */
    public record ResourcePack(
            boolean required,
            PackHosting hosting,
            int httpPort,
            String httpPublicUrl,
            String phpUploadUrl,
            String phpToken,
            String phpPublicUrl,
            String copyPath,
            String copyPublicUrl,
            String exportPath
    ) {
    }
}
