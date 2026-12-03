package com.urlcustomdiscs.mod.bedrock;

import com.urlcustomdiscs.bedrock.GeyserMapping;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.remote.ApiSync;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The Bedrock pack built by the API, downloaded here because Geyser serves packs from files (plugin:
 * ApiBedrockPack). Kept in config/urlcustomdiscs/pack/bedrock/, copied to bedrock.export-path if set.
 */
public final class ModApiBedrockPack implements ApiSync.BedrockSink {

    public static final String PACK_FILE = "URLCustomDiscs.mcpack";

    /** The pack file Geyser gives to Bedrock players, and its version. */
    public record Latest(Path file, int version) {
    }

    private final Supplier<ModConfig> config;
    private final Path packDir;
    private final IntConsumer onNewVersion;
    private final Logger logger;
    private volatile Latest latest;

    /** @param onNewVersion called (on the API thread) with each new version. */
    public ModApiBedrockPack(Supplier<ModConfig> config, Path packDir, IntConsumer onNewVersion, Logger logger) {
        this.config = config;
        this.packDir = packDir;
        this.onNewVersion = onNewVersion;
        this.logger = logger;
    }

    /** Null until the API sent a pack. */
    public Latest latest() {
        return latest;
    }

    @Override
    public int currentVersion() {
        Latest current = latest;
        return current == null ? -1 : current.version();
    }

    @Override
    public void accept(Path file, int version, int discCount) {
        Path target = packDir.resolve(PACK_FILE);
        try {
            Files.createDirectories(packDir);
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.error("Could not save the Bedrock pack: {}", e.getMessage());
            return;
        }
        latest = new Latest(target, version);
        logger.info("Bedrock resource pack version {} received from the API.", version);
        export(target);
        // Even the first version: it can arrive while Bedrock players are already online (e.g. the first disc
        // of a newly registered server). At startup nobody is online yet, so nobody is asked.
        onNewVersion.accept(version);
    }

    private void export(Path pack) {
        String exportPath = config.get().bedrockExportPath();
        if (exportPath.isEmpty()) {
            return;
        }
        Path dir = Path.of(exportPath);
        try {
            Files.createDirectories(dir);
            Files.copy(pack, dir.resolve(PACK_FILE), StandardCopyOption.REPLACE_EXISTING);
            GeyserMapping.writeTo(dir.resolve(GeyserMapping.FILE_NAME));
        } catch (IOException e) {
            logger.error("Could not export the Bedrock pack to {}: {}", dir, e.getMessage());
        }
    }
}
