package com.urlcustomdiscs.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.jukebox.SlotKeys;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the Java resource pack from scratch, from the disc list and the audio library:
 * <pre>
 * pack.mcmeta
 * pack.png                                      pack icon
 * assets/urlcustomdiscs/sounds.json             slot_N → discs/&lt;id&gt;.ogg
 * assets/urlcustomdiscs/sounds/discs/&lt;id&gt;.ogg
 * assets/urlcustomdiscs/lang/en_us.json         Now Playing and item names
 * assets/urlcustomdiscs/items/slot_N.json       item model of each used slot → models/item/custom_disc
 * assets/urlcustomdiscs/models/item/custom_disc.json
 * assets/urlcustomdiscs/textures/item/custom_disc.png   texture shared by every disc
 * legacy/assets/minecraft/models/item/music_disc_13.json   only with the legacy option, see below
 * legacy/assets/minecraft/items/music_disc_13.json
 * </pre>
 * Legacy option (servers on Minecraft 1.21 to 1.21.5 whose discs carry custom_model_data instead of an item_model:
 * the mod before 1.21.4, the plugin before 1.21.6): the pack also accepts their formats, and an overlay that only
 * they apply sends custom_model_data to our model, through the old model overrides (1.21 to 1.21.3) and the item
 * definition (1.21.4 and 1.21.5, which ignore the overrides). Without it, newer clients never receive that folder.
 * The zip is deterministic (sorted entries, fixed dates): the same discs always give the same
 * SHA-1, so players do not download a pack that did not change.
 */
public final class JavaPackBuilder {

    /**
     * Resource pack format of Minecraft 1.21.4 (46), the oldest version the item model definitions in
     * assets/.../items/ work with. No upper limit: the pack only uses long-stable features.
     */
    private static final int MIN_PACK_FORMAT = 46;
    private static final int MAX_PACK_FORMAT = 999;
    /** Legacy option: Minecraft 1.21 (34) to 1.21.5 (55, up to 62, the last format before 1.21.6). */
    private static final int LEGACY_MIN_PACK_FORMAT = 34;
    private static final int LEGACY_MAX_PACK_FORMAT = 62;
    private static final String LEGACY_OVERLAY = "legacy";
    /** The vanilla disc every custom disc is based on (same as the plugin and the mod). */
    private static final String BASE_DISC = "music_disc_13";

    private static final String ASSETS = "assets/" + SlotKeys.NAMESPACE + "/";
    private static final String DISC_MODEL = "item/custom_disc";
    /** 1980-01-01, the earliest date a zip can store. */
    private static final long FIXED_ENTRY_TIME = 315532800000L;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final AudioLibrary library;
    private final boolean legacy;

    public JavaPackBuilder(AudioLibrary library) {
        this(library, false);
    }

    /** @param legacy also for Minecraft 1.21 to 1.21.3, see the class comment. */
    public JavaPackBuilder(AudioLibrary library, boolean legacy) {
        this.library = library;
        this.legacy = legacy;
    }

    /** Builds into {@code tempDir}, then replaces {@code output} in one move. */
    public PackBuild build(List<Disc> allDiscs, Path output, Path tempDir) throws IOException {
        List<Disc> discs = new ArrayList<>();
        List<String> missingAudio = new ArrayList<>();
        for (Disc disc : allDiscs) {
            if (disc.status() != DiscStatus.READY) {
                continue;
            }
            if (library.contains(disc.id())) {
                discs.add(disc);
            } else {
                missingAudio.add(disc.id());
            }
        }
        discs.sort(Comparator.comparingInt(Disc::slot));

        Files.createDirectories(tempDir);
        Path temp = Files.createTempFile(tempDir, "java-pack-", ".zip");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temp))) {
                writeJson(zip, "pack.mcmeta", packMeta(legacy));
                writeBytes(zip, "pack.png", PackAssets.packIcon());
                writeJson(zip, ASSETS + "models/" + DISC_MODEL + ".json", discModel());
                writeBytes(zip, ASSETS + "textures/" + DISC_MODEL + ".png", PackAssets.discTexture());
                writeJson(zip, ASSETS + "sounds.json", sounds(discs));
                writeJson(zip, ASSETS + "lang/en_us.json", lang(discs));
                for (Disc disc : discs) {
                    writeJson(zip, ASSETS + "items/" + SlotKeys.path(disc.slot()) + ".json", itemModel());
                }
                if (legacy) {
                    writeJson(zip, LEGACY_OVERLAY + "/assets/minecraft/models/item/" + BASE_DISC + ".json",
                            legacyBaseDiscModel());
                    writeJson(zip, LEGACY_OVERLAY + "/assets/minecraft/items/" + BASE_DISC + ".json",
                            legacyBaseDiscItem());
                }
                // Ogg Vorbis is already compressed: storing it as is is faster and not bigger.
                zip.setLevel(Deflater.NO_COMPRESSION);
                for (Disc disc : discs) {
                    writeFile(zip, audioEntry(disc.id()), library.file(disc.id()));
                }
            }
            String sha1 = sha1(temp);
            Files.createDirectories(output.getParent());
            move(temp, output);
            return new PackBuild(output, sha1, discs.size(), List.copyOf(missingAudio));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Where a disc's audio is in the zip. The API reads the previous pack's audio back from there. */
    public static String audioEntry(String discId) {
        return ASSETS + "sounds/discs/" + discId + ".ogg";
    }

    private static JsonObject packMeta(boolean legacy) {
        int min = legacy ? LEGACY_MIN_PACK_FORMAT : MIN_PACK_FORMAT;
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "URLCustomDiscs");
        // 1.21.9 and newer read min_format/max_format. Older versions (format below 65) read pack_format and
        // supported_formats, which must then also be there and give the same range.
        pack.addProperty("pack_format", min);
        pack.add("supported_formats", range(min, MAX_PACK_FORMAT));
        pack.addProperty("min_format", min);
        pack.addProperty("max_format", MAX_PACK_FORMAT);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        if (legacy) {
            // Same two spellings for the overlay range: "formats" for older versions, min/max_format for 1.21.9+.
            JsonObject entry = new JsonObject();
            entry.add("formats", range(LEGACY_MIN_PACK_FORMAT, LEGACY_MAX_PACK_FORMAT));
            entry.addProperty("min_format", LEGACY_MIN_PACK_FORMAT);
            entry.addProperty("max_format", LEGACY_MAX_PACK_FORMAT);
            entry.addProperty("directory", LEGACY_OVERLAY);
            JsonArray entries = new JsonArray();
            entries.add(entry);
            JsonObject overlays = new JsonObject();
            overlays.add("entries", entries);
            root.add("overlays", overlays);
        }
        return root;
    }

    private static JsonArray range(int min, int max) {
        JsonArray range = new JsonArray();
        range.add(min);
        range.add(max);
        return range;
    }

    /**
     * Minecraft 1.21.4 and 1.21.5: the base disc's item definition, sending custom_model_data from our base up to our
     * model, anything else (real "13" discs) to the vanilla model.
     */
    private static JsonObject legacyBaseDiscItem() {
        JsonObject ours = new JsonObject();
        ours.addProperty("type", "minecraft:model");
        ours.addProperty("model", SlotKeys.NAMESPACE + ":" + DISC_MODEL);
        JsonObject entry = new JsonObject();
        entry.addProperty("threshold", SlotKeys.LEGACY_MODEL_DATA_BASE);
        entry.add("model", ours);
        JsonArray entries = new JsonArray();
        entries.add(entry);
        JsonObject vanilla = new JsonObject();
        vanilla.addProperty("type", "minecraft:model");
        vanilla.addProperty("model", "minecraft:item/" + BASE_DISC);
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:range_dispatch");
        model.addProperty("property", "minecraft:custom_model_data");
        model.addProperty("index", 0);
        model.add("entries", entries);
        model.add("fallback", vanilla);
        JsonObject root = new JsonObject();
        root.add("model", model);
        return root;
    }

    /**
     * Minecraft 1.21 to 1.21.3: the vanilla model of the base disc, plus one override. An override applies from its
     * custom_model_data up, and every slot looks the same, so one is enough: real "13" discs (no custom_model_data)
     * keep their look.
     */
    private static JsonObject legacyBaseDiscModel() {
        JsonObject textures = new JsonObject();
        textures.addProperty("layer0", "minecraft:item/" + BASE_DISC);
        JsonObject predicate = new JsonObject();
        predicate.addProperty("custom_model_data", SlotKeys.LEGACY_MODEL_DATA_BASE);
        JsonObject override = new JsonObject();
        override.add("predicate", predicate);
        override.addProperty("model", SlotKeys.NAMESPACE + ":" + DISC_MODEL);
        JsonArray overrides = new JsonArray();
        overrides.add(override);
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:item/template_music_disc");
        root.add("textures", textures);
        root.add("overrides", overrides);
        return root;
    }

    /** Sound event urlcustomdiscs:slot_N (what the slot's jukebox song plays) → the disc's .ogg. */
    private static JsonObject sounds(List<Disc> discs) {
        JsonObject root = new JsonObject();
        for (Disc disc : discs) {
            JsonObject sound = new JsonObject();
            sound.addProperty("name", SlotKeys.NAMESPACE + ":discs/" + disc.id());
            sound.addProperty("stream", true);
            JsonArray sounds = new JsonArray();
            sounds.add(sound);
            JsonObject event = new JsonObject();
            event.add("sounds", sounds);
            root.add(SlotKeys.path(disc.slot()), event);
        }
        return root;
    }

    /** Same keys as {@link SlotKeys#descriptionKey} and {@link SlotKeys#nameKey}. */
    private static JsonObject lang(List<Disc> discs) {
        JsonObject root = new JsonObject();
        for (Disc disc : discs) {
            // In translations "%" starts a placeholder: "%%" prints a single "%".
            String text = disc.displayName().replace("%", "%%");
            root.addProperty(SlotKeys.descriptionKey(disc.slot()), text);
            root.addProperty(SlotKeys.nameKey(disc.slot()), text);
        }
        return root;
    }

    /** Every slot shows the same disc model. */
    private static JsonObject itemModel() {
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:model");
        model.addProperty("model", SlotKeys.NAMESPACE + ":" + DISC_MODEL);
        JsonObject root = new JsonObject();
        root.add("model", model);
        return root;
    }

    /** A flat item, like the vanilla discs, with our texture. */
    private static JsonObject discModel() {
        JsonObject textures = new JsonObject();
        textures.addProperty("layer0", SlotKeys.NAMESPACE + ":" + DISC_MODEL);
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:item/generated");
        root.add("textures", textures);
        return root;
    }

    private static void writeJson(ZipOutputStream zip, String name, JsonObject json) throws IOException {
        writeBytes(zip, name, GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBytes(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(entry(name));
        zip.write(content);
        zip.closeEntry();
    }

    private static void writeFile(ZipOutputStream zip, String name, Path file) throws IOException {
        zip.putNextEntry(entry(name));
        Files.copy(file, zip);
        zip.closeEntry();
    }

    private static ZipEntry entry(String name) {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(FIXED_ENTRY_TIME);
        return entry;
    }

    private static String sha1(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is always available", e);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
