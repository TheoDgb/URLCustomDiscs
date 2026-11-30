package com.urlcustomdiscs.pack;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * Images put in both resource packs, read from {@code core/src/main/resources/pack-assets/}:
 * <ul>
 *   <li>{@code pack.png}: the pack icon (Java pack.png, Bedrock pack_icon.png)</li>
 *   <li>{@code disc.png}: the 16x16 texture shared by every custom disc</li>
 * </ul>
 */
public final class PackAssets {

    private static final byte[] PACK_ICON = read("pack.png");
    private static final byte[] DISC_TEXTURE = read("disc.png");

    private PackAssets() {
    }

    public static byte[] packIcon() {
        return PACK_ICON.clone();
    }

    public static byte[] discTexture() {
        return DISC_TEXTURE.clone();
    }

    private static byte[] read(String name) {
        try (InputStream in = PackAssets.class.getResourceAsStream("/pack-assets/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Missing pack-assets/" + name + " in the jar");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read pack-assets/" + name, e);
        }
    }
}
