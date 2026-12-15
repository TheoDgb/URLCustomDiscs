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
 * </pre>
 * The zip is deterministic (sorted entries, fixed dates): the same discs always give the same
 * SHA-1, so players do not download a pack that did not change.
 */
public final class JavaPackBuilder {

    /**
     * Resource pack format of Minecraft 1.21.5 (55), the oldest version the plugin or the mod supports (item model
     * definitions in assets/.../items/ need 1.21.4). No upper limit: the pack only uses long-stable features.
     */
    private static final int MIN_PACK_FORMAT = 55;
    private static final int MAX_PACK_FORMAT = 999;

    private static final String ASSETS = "assets/" + SlotKeys.NAMESPACE + "/";
    private static final String DISC_MODEL = "item/custom_disc";
    /** 1980-01-01, the earliest date a zip can store. */
    private static final long FIXED_ENTRY_TIME = 315532800000L;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final AudioLibrary library;

    public JavaPackBuilder(AudioLibrary library) {
        this.library = library;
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
                writeJson(zip, "pack.mcmeta", packMeta());
                writeBytes(zip, "pack.png", PackAssets.packIcon());
                writeJson(zip, ASSETS + "models/" + DISC_MODEL + ".json", discModel());
                writeBytes(zip, ASSETS + "textures/" + DISC_MODEL + ".png", PackAssets.discTexture());
                writeJson(zip, ASSETS + "sounds.json", sounds(discs));
                writeJson(zip, ASSETS + "lang/en_us.json", lang(discs));
                for (Disc disc : discs) {
                    writeJson(zip, ASSETS + "items/" + SlotKeys.path(disc.slot()) + ".json", itemModel());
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

    private static JsonObject packMeta() {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "URLCustomDiscs");
        // 1.21.9 and newer read min_format/max_format. Older versions (format below 65) read pack_format and
        // supported_formats, which must then also be there and give the same range.
        pack.addProperty("pack_format", MIN_PACK_FORMAT);
        JsonArray supported = new JsonArray();
        supported.add(MIN_PACK_FORMAT);
        supported.add(MAX_PACK_FORMAT);
        pack.add("supported_formats", supported);
        pack.addProperty("min_format", MIN_PACK_FORMAT);
        pack.addProperty("max_format", MAX_PACK_FORMAT);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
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
