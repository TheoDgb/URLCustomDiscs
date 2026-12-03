package com.urlcustomdiscs.bedrock;

import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.pack.PackBuild;
import com.urlcustomdiscs.pack.PackService;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Rebuilds the Bedrock pack right after each Java pack build (on the pack thread), exports it when
 * configured, and reports new versions so Bedrock players can be offered a reconnection.
 */
public final class BedrockPackService implements PackService.BuildListener {

    public static final String PACK_FILE = "URLCustomDiscs.mcpack";

    private final BedrockPackBuilder builder;
    private final DiscService discs;
    /** bedrock.export-path, read at each build; empty: no export. */
    private final Supplier<String> exportPath;
    private final Path packDir;
    private final Path tempDir;
    private final Consumer<BedrockPackBuilder.Result> onNewVersion;
    private final Logger logger;
    private volatile BedrockPackBuilder.Result latest;

    public BedrockPackService(BedrockPackBuilder builder, DiscService discs, Supplier<String> exportPath, Path packDir,
                              Path tempDir, Consumer<BedrockPackBuilder.Result> onNewVersion, Logger logger) {
        this.builder = builder;
        this.discs = discs;
        this.exportPath = exportPath;
        this.packDir = packDir;
        this.tempDir = tempDir;
        this.onNewVersion = onNewVersion;
        this.logger = logger;
    }

    public Optional<BedrockPackBuilder.Result> latest() {
        return Optional.ofNullable(latest);
    }

    @Override
    public void onBuilt(PackBuild javaBuild) {
        BedrockPackBuilder.Result result;
        try {
            result = builder.build(discs.all(), packDir.resolve(PACK_FILE), packDir.resolve("state.json"), tempDir);
        } catch (IOException e) {
            logger.error("Could not build the Bedrock resource pack.", e);
            return;
        }
        BedrockPackBuilder.Result previous = latest;
        latest = result;
        if (result.changed()) {
            logger.info("Bedrock resource pack built: {} disc(s), version {}.", result.discCount(), result.version());
        }
        export(result);
        // At startup there is no previous build: nobody to prompt yet.
        if (result.changed() && previous != null) {
            onNewVersion.accept(result);
        }
    }

    /** For Geyser on a proxy: the pack and the mapping are copied where the admin syncs them from. */
    private void export(BedrockPackBuilder.Result result) {
        String path = exportPath.get();
        if (path == null || path.isEmpty()) {
            return;
        }
        Path dir = Path.of(path);
        try {
            Files.createDirectories(dir);
            Files.copy(result.file(), dir.resolve(PACK_FILE), StandardCopyOption.REPLACE_EXISTING);
            GeyserMapping.writeTo(dir.resolve(GeyserMapping.FILE_NAME));
        } catch (IOException e) {
            logger.error("Could not export the Bedrock pack to {}: {}", dir, e.getMessage());
        }
    }
}
