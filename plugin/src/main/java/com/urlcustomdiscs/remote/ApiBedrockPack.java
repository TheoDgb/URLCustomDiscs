package com.urlcustomdiscs.remote;

import com.urlcustomdiscs.bedrock.BedrockPackBuilder;
import com.urlcustomdiscs.bedrock.BedrockPackService;
import com.urlcustomdiscs.bedrock.GeyserMapping;
import com.urlcustomdiscs.config.ConfigService;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * API mode: the Bedrock pack built by the API, downloaded here because Geyser serves packs from files.
 * Same file, export and reload prompt as the self-hosted {@link BedrockPackService}.
 */
public final class ApiBedrockPack implements ApiSync.BedrockSink {

    private final ConfigService config;
    private final Path packDir;
    private final Consumer<BedrockPackBuilder.Result> onNewVersion;
    private final Logger logger;
    private volatile BedrockPackBuilder.Result latest;

    public ApiBedrockPack(ConfigService config, Path packDir, Consumer<BedrockPackBuilder.Result> onNewVersion, Logger logger) {
        this.config = config;
        this.packDir = packDir;
        this.onNewVersion = onNewVersion;
        this.logger = logger;
    }

    public Optional<BedrockPackBuilder.Result> latest() {
        return Optional.ofNullable(latest);
    }

    @Override
    public int currentVersion() {
        BedrockPackBuilder.Result current = latest;
        return current == null ? -1 : current.version();
    }

    @Override
    public void accept(Path file, int version, int discCount) {
        Path target = packDir.resolve(BedrockPackService.PACK_FILE);
        try {
            Files.createDirectories(packDir);
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.error("Could not save the Bedrock pack: {}", e.getMessage());
            return;
        }
        BedrockPackBuilder.Result result = new BedrockPackBuilder.Result(target, version, "", true, Math.max(discCount, 0));
        latest = result;
        logger.info("Bedrock resource pack version {} received from the API.", version);
        export(target);
        // Even the first version: in API mode it can arrive while Bedrock players are already online (e.g. the
        // first disc of a newly registered server). At startup nobody is online yet, so nobody is asked.
        onNewVersion.accept(result);
    }

    private void export(Path pack) {
        String exportPath = config.get().bedrock().exportPath();
        if (exportPath.isEmpty()) {
            return;
        }
        Path dir = Path.of(exportPath);
        try {
            Files.createDirectories(dir);
            Files.copy(pack, dir.resolve(BedrockPackService.PACK_FILE), StandardCopyOption.REPLACE_EXISTING);
            GeyserMapping.writeTo(dir.resolve(GeyserMapping.FILE_NAME));
        } catch (IOException e) {
            logger.error("Could not export the Bedrock pack to {}: {}", dir, e.getMessage());
        }
    }
}
