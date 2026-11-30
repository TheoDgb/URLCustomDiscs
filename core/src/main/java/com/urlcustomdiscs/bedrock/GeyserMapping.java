package com.urlcustomdiscs.bedrock;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.jukebox.SlotKeys;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Geyser custom item mapping (format 2, based on item_model): one Bedrock item per slot, all with the
 * same icon. It never changes, because discs only change what the pack puts behind each slot.
 * Geyser reads it at its own startup, from its custom_mappings folder.
 */
public final class GeyserMapping {

    public static final String FILE_NAME = "urlcustomdiscs.json";
    /** Same key as the icons declared in the Bedrock pack's item_texture.json. */
    static final String ICON_PREFIX = SlotKeys.NAMESPACE + ".slot_";

    private GeyserMapping() {
    }

    public static String json() {
        JsonArray definitions = new JsonArray();
        for (int slot = 0; slot < SlotKeys.SLOT_COUNT; slot++) {
            JsonObject options = new JsonObject();
            options.addProperty("icon", ICON_PREFIX + slot);
            JsonObject definition = new JsonObject();
            definition.addProperty("type", "definition");
            definition.addProperty("model", SlotKeys.key(slot));
            definition.addProperty("bedrock_identifier", SlotKeys.key(slot));
            // The disc's real name comes from the item itself (its fallback name).
            definition.addProperty("display_name", SlotKeys.GENERIC_NAME);
            definition.add("bedrock_options", options);
            definitions.add(definition);
        }
        JsonObject items = new JsonObject();
        items.add("minecraft:music_disc_13", definitions);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", 2);
        root.add("items", items);
        return new GsonBuilder().setPrettyPrinting().create().toJson(root);
    }

    /** Writes the mapping unless the same content is already there. Returns true if the file changed. */
    public static boolean writeTo(Path file) throws IOException {
        String content = json();
        if (Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).equals(content)) {
            return false;
        }
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return true;
    }
}
