package com.urlcustomdiscs;

import com.urlcustomdiscs.bedrock.BedrockMode;
import com.urlcustomdiscs.bedrock.GeyserMapping;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.storage.DiscStore;
import com.urlcustomdiscs.jukebox.JukeboxSlots;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.registry.event.RegistryEvents;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Runs before the server is fully started, before worlds load and registries are frozen.
 *
 * <p>Registers the pool of jukebox song slots. The registry is frozen after startup, so discs
 * created later take a free slot instead of registering a new song.
 */
@SuppressWarnings("UnstableApiUsage")
public final class URLCustomDiscsBootstrap implements PluginBootstrap {

    @Override
    public void bootstrap(BootstrapContext context) {
        Map<Integer, String> namesBySlot = loadNamesBySlot(context);

        context.getLifecycleManager().registerEventHandler(RegistryEvents.JUKEBOX_SONG.compose(), event -> {
            for (int slot = 0; slot < JukeboxSlots.SLOT_COUNT; slot++) {
                final int s = slot;
                // The fallback is what Bedrock players see in Now Playing: it can only be set here, at startup.
                String fallback = namesBySlot.getOrDefault(s, JukeboxSlots.GENERIC_NAME);
                event.registry().register(JukeboxSlots.songKey(s), builder -> builder
                        .soundEvent(sound -> sound.empty().location(JukeboxSlots.soundKey(s)))
                        .description(JukeboxSlots.description(s, fallback))
                        .lengthInSeconds(JukeboxSlots.SLOT_LENGTH_SECONDS)
                        .comparatorOutput(15));
            }
            context.getLogger().info("Registered {} jukebox song slots.", JukeboxSlots.SLOT_COUNT);
        });

        installGeyserMapping(context);
    }

    /**
     * Geyser reads its custom item mappings when it starts, which happens after this bootstrap:
     * writing the mapping here makes it count from this very startup.
     */
    private static void installGeyserMapping(BootstrapContext context) {
        Path geyserFolder = context.getDataDirectory().getParent().resolve("Geyser-Spigot");
        if (!Files.isDirectory(geyserFolder)) {
            return;
        }
        File config = context.getDataDirectory().resolve("config.yml").toFile();
        if (config.isFile()
                && BedrockMode.fromConfig(YamlConfiguration.loadConfiguration(config).getString("bedrock.enabled")) == BedrockMode.OFF) {
            return;
        }
        try {
            if (GeyserMapping.writeTo(geyserFolder.resolve("custom_mappings").resolve(GeyserMapping.FILE_NAME))) {
                context.getLogger().info("Installed the disc item mapping for Geyser.");
            }
        } catch (IOException | RuntimeException e) {
            context.getLogger().warn("Could not install the Geyser item mapping: {}", e.getMessage());
        }
    }

    private static Map<Integer, String> loadNamesBySlot(BootstrapContext context) {
        Map<Integer, String> names = new HashMap<>();
        try {
            for (Disc disc : new DiscStore(context.getDataDirectory()).load().discs()) {
                if (disc != null && disc.displayName() != null && JukeboxSlots.isValid(disc.slot())) {
                    names.putIfAbsent(disc.slot(), disc.displayName());
                }
            }
        } catch (IOException | RuntimeException e) {
            // Not fatal: Bedrock players just see the generic name until the next restart.
            context.getLogger().warn("Could not read {} at startup: {}", DiscStore.RELATIVE_PATH, e.getMessage());
        }
        return names;
    }
}
