package com.urlcustomdiscs.bedrock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.audio.AudioLibrary;
import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscStatus;
import com.urlcustomdiscs.jukebox.SlotKeys;
import com.urlcustomdiscs.pack.PackAssets;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the Bedrock resource pack (.mcpack) from the same discs and audio as the Java pack:
 * <pre>
 * manifest.json                       ids unique to this pack, version raised whenever the content changes
 * pack_icon.png
 * sounds/sound_definitions.json       "urlcustomdiscs:slot_N" → the disc's .ogg (the name Geyser plays)
 * sounds/urlcustomdiscs/&lt;id&gt;.ogg
 * textures/item_texture.json          icon of every slot item from {@link GeyserMapping}
 * textures/items/urlcustomdiscs_disc.png
 * </pre>
 * Bedrock clients keep packs in cache by id and version: without a new version they would keep the old one.
 */
public final class BedrockPackBuilder {

    /**
     * @param version manifest patch version.
     * @param contentHash hash of everything but the manifest, to tell whether the next build changed something.
     * @param changed false when the content is the same as last time (same version, clients keep their cache).
     */
    public record Result(Path file, int version, String contentHash, boolean changed, int discCount) {
    }

    /**
     * What the previous build produced.
     *
     * @param packId identity of this server's pack, never shared with another server. Bedrock clients cache a
     *               pack by its manifest ids and version: two servers (or one server re-registered on the API)
     *               with the same ids and the same version number would make a client reuse the wrong cached
     *               pack, without the new discs' sounds.
     */
    public record PreviousBuild(String packId, String contentHash, int version) {
    }
    private static final String ICON_PATH = "textures/items/urlcustomdiscs_disc";
    private static final long FIXED_ENTRY_TIME = 315532800000L;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final AudioLibrary library;

    public BedrockPackBuilder(AudioLibrary library) {
        this.library = library;
    }

    /**
     * Builds into {@code tempDir} then replaces {@code output}. {@code stateFile} remembers the last content
     * hash and version, so the version only goes up when something really changed.
     */
    public Result build(List<Disc> allDiscs, Path output, Path stateFile, Path tempDir) throws IOException {
        PackState previous = PackState.read(stateFile);
        Result result = build(allDiscs, output, tempDir,
                new PreviousBuild(previous.packId(), previous.contentHash(), previous.version()));
        new PackState(previous.packId(), result.contentHash(), result.version()).write(stateFile);
        return result;
    }

    /** Same, for a caller that keeps the previous hash and version itself (the API, in its database). */
    public Result build(List<Disc> allDiscs, Path output, Path tempDir, PreviousBuild previous) throws IOException {
        List<Disc> discs = new ArrayList<>();
        for (Disc disc : allDiscs) {
            if (disc.status() == DiscStatus.READY && library.contains(disc.id())) {
                discs.add(disc);
            }
        }
        discs.sort(Comparator.comparingInt(Disc::slot));

        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("sounds/sound_definitions.json", json(soundDefinitions(discs)));
        files.put("textures/item_texture.json", json(itemTextures()));
        files.put("pack_icon.png", PackAssets.packIcon());
        files.put(ICON_PATH + ".png", PackAssets.discTexture());

        String contentHash = contentHash(previous.packId(), files, discs);
        // Same content, same version: the zip is identical, so clients can keep their cached copy.
        boolean changed = !contentHash.equals(previous.contentHash());
        int version = changed ? previous.version() + 1 : previous.version();

        Files.createDirectories(tempDir);
        Path temp = Files.createTempFile(tempDir, "bedrock-pack-", ".mcpack");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temp))) {
                write(zip, "manifest.json", json(manifest(version, previous.packId())));
                for (Map.Entry<String, byte[]> file : files.entrySet()) {
                    write(zip, file.getKey(), file.getValue());
                }
                zip.setLevel(Deflater.NO_COMPRESSION);
                for (Disc disc : discs) {
                    zip.putNextEntry(entry("sounds/" + SlotKeys.NAMESPACE + "/" + disc.id() + ".ogg"));
                    Files.copy(library.file(disc.id()), zip);
                    zip.closeEntry();
                }
            }
            Files.createDirectories(output.getParent());
            move(temp, output);
        } finally {
            Files.deleteIfExists(temp);
        }
        return new Result(output, version, contentHash, changed, discs.size());
    }

    private static JsonObject manifest(int version, String packId) {
        UUID headerUuid = UUID.nameUUIDFromBytes(("URLCustomDiscs:bedrock-pack:" + packId + ":header").getBytes(StandardCharsets.UTF_8));
        UUID moduleUuid = UUID.nameUUIDFromBytes(("URLCustomDiscs:bedrock-pack:" + packId + ":module").getBytes(StandardCharsets.UTF_8));
        JsonObject header = new JsonObject();
        header.addProperty("name", "URLCustomDiscs");
        header.addProperty("description", "Custom music discs");
        header.addProperty("uuid", headerUuid.toString());
        header.add("version", versionArray(version));
        header.add("min_engine_version", array(1, 21, 0));
        JsonObject module = new JsonObject();
        module.addProperty("type", "resources");
        module.addProperty("uuid", moduleUuid.toString());
        module.add("version", versionArray(version));
        JsonArray modules = new JsonArray();
        modules.add(module);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", 2);
        root.add("header", header);
        root.add("modules", modules);
        return root;
    }

    private static JsonObject soundDefinitions(List<Disc> discs) {
        JsonObject definitions = new JsonObject();
        for (Disc disc : discs) {
            JsonObject sound = new JsonObject();
            sound.addProperty("name", "sounds/" + SlotKeys.NAMESPACE + "/" + disc.id());
            sound.addProperty("stream", true);
            sound.addProperty("load_on_low_memory", true);
            if (disc.mode() == AudioMode.STEREO) {
                // Bedrock plays every sound in 3D (mono, fading with distance) unless told otherwise.
                // Java plays stereo files without positioning: do the same here.
                sound.addProperty("is3D", false);
            }
            JsonArray sounds = new JsonArray();
            sounds.add(sound);
            JsonObject definition = new JsonObject();
            definition.addProperty("category", "record");
            // Geyser plays jukebox songs at volume 4: without a limit, a mono disc can still be heard,
            // faintly, very far away. 64 blocks, like a jukebox on Java.
            definition.addProperty("max_distance", 64.0);
            definition.add("sounds", sounds);
            // Geyser plays the jukebox song's sound event name as is.
            definitions.add(SlotKeys.key(disc.slot()), definition);
        }
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.14.0");
        root.add("sound_definitions", definitions);
        return root;
    }

    /** Every slot item of the mapping uses the same disc icon. */
    private static JsonObject itemTextures() {
        JsonObject data = new JsonObject();
        for (int slot = 0; slot < SlotKeys.SLOT_COUNT; slot++) {
            JsonObject texture = new JsonObject();
            texture.addProperty("textures", ICON_PATH);
            data.add(GeyserMapping.ICON_PREFIX + slot, texture);
        }
        JsonObject root = new JsonObject();
        root.addProperty("resource_pack_name", SlotKeys.NAMESPACE);
        root.addProperty("texture_name", "atlas.items");
        root.add("texture_data", data);
        return root;
    }

    /**
     * Hash of everything but the manifest (whose version depends on this hash), and of the pack id: a pack
     * built under another id (e.g. before pack ids existed) counts as changed, so it is rebuilt with the new ids.
     */
    private String contentHash(String packId, Map<String, byte[]> files, List<Disc> discs) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            digest.update(("pack-id:" + packId + "\n").getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                digest.update(file.getKey().getBytes(StandardCharsets.UTF_8));
                digest.update(file.getValue());
            }
            for (Disc disc : discs) {
                digest.update(disc.id().getBytes(StandardCharsets.UTF_8));
                try (InputStream in = new DigestInputStream(Files.newInputStream(library.file(disc.id())), digest)) {
                    in.transferTo(OutputStream.nullOutputStream());
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is always available", e);
        }
    }

    private static JsonArray versionArray(int version) {
        return array(1, 0, version);
    }

    private static JsonArray array(int... values) {
        JsonArray array = new JsonArray();
        for (int value : values) {
            array.add(value);
        }
        return array;
    }

    private static byte[] json(JsonObject object) {
        return GSON.toJson(object).getBytes(StandardCharsets.UTF_8);
    }

    private static void write(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(entry(name));
        zip.write(content);
        zip.closeEntry();
    }

    private static ZipEntry entry(String name) {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(FIXED_ENTRY_TIME);
        return entry;
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** pack/bedrock/state.json */
    /** pack/bedrock/state.json in self-hosted mode. The pack id is drawn once, then kept. */
    private record PackState(String packId, String contentHash, int version) {

        static PackState read(Path file) {
            try {
                if (Files.isRegularFile(file)) {
                    PackState state = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), PackState.class);
                    if (state != null && state.contentHash() != null) {
                        // A state.json from before pack ids: draw one now (clients download the pack once more).
                        String packId = state.packId() == null || state.packId().isBlank()
                                ? UUID.randomUUID().toString() : state.packId();
                        return new PackState(packId, state.contentHash(), state.version());
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // Unknown state: start again with a new pack id, so no client reuses an old cached pack.
            }
            return new PackState(UUID.randomUUID().toString(), "", 0);
        }

        void write(Path file) throws IOException {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
        }
    }
}
