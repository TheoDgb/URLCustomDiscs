package com.urlcustomdiscs;

import com.urlcustomdiscs.bedrock.BedrockMode;
import com.urlcustomdiscs.bedrock.GeyserMapping;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.storage.DiscStore;
import com.urlcustomdiscs.jukebox.JukeboxSlots;
import com.urlcustomdiscs.jukebox.SlotDatapack;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs before the server is fully started, before worlds load and registries are frozen.
 *
 * <p>Declares the pool of jukebox song slots. The registry is frozen after startup, so discs
 * created later take a free slot instead of registering a new song. Paper 1.21 to 1.21.5 have no
 * registry API for jukebox songs: the slots come from a datapack written into the main world here,
 * before the worlds load (see {@link SlotDatapack}).
 */
@SuppressWarnings("UnstableApiUsage")
public final class URLCustomDiscsBootstrap implements PluginBootstrap {

    @Override
    public void bootstrap(BootstrapContext context) {
        Map<Integer, String> namesBySlot = loadNamesBySlot(context);

        try {
            Path world = mainWorldFolder();
            SlotDatapack.write(world, namesBySlot);
            context.getLogger().info("Wrote {} jukebox song slots to {}.", JukeboxSlots.SLOT_COUNT,
                    world.resolve("datapacks").resolve(SlotDatapack.FOLDER_NAME));
        } catch (IOException | RuntimeException e) {
            context.getLogger().error("Could not write the jukebox song datapack: custom discs will not play.", e);
        }

        installGeyserMapping(context);
    }

    /** Where the server will look for the datapacks (see SlotDatapack#worldFolder). */
    private static Path mainWorldFolder() throws IOException {
        Path serverRoot = Path.of("").toAbsolutePath();
        File bukkitYml = serverRoot.resolve(SlotDatapack.option(serverArgs(), "--bukkit-settings").orElse("bukkit.yml")).toFile();
        String container = bukkitYml.isFile()
                ? YamlConfiguration.loadConfiguration(bukkitYml).getString("settings.world-container")
                : null;
        return SlotDatapack.worldFolder(serverRoot, container, serverArgs());
    }

    /** The server's own arguments (after the jar or main class), empty if the system does not give them. */
    private static List<String> serverArgs() {
        return SlotDatapack.serverArgs(ProcessHandle.current().info().arguments().map(List::of).orElse(List.of()));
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
