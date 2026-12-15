package com.urlcustomdiscs.mod.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Client mode, server to player: every disc of the server and the audio file each slot plays. Sent at join and
 * after every change. The player then asks for the files it does not have yet ({@link AudioRequestPayload}).
 */
public record DiscCatalogPayload(int protocol, List<Entry> entries) implements CustomPacketPayload {

    /** Raised when the messages change in a way older versions cannot read. */
    public static final int PROTOCOL = 1;
    public static final int MAX_ENTRIES = 512;

    public static final Type<DiscCatalogPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("urlcustomdiscs", "catalog"));
    public static final StreamCodec<FriendlyByteBuf, DiscCatalogPayload> CODEC =
            CustomPacketPayload.codec(DiscCatalogPayload::write, DiscCatalogPayload::read);

    /**
     * @param hash   SHA-256 of the file: the name it is cached under on the player's side.
     * @param format "ogg", "mp3", "wav" or "flac".
     * @param stereo plays in stereo (heard the same everywhere) instead of from the jukebox.
     */
    public record Entry(int slot, String name, byte[] hash, String format, long size, boolean stereo) {
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(protocol);
        buf.writeVarInt(entries.size());
        for (Entry entry : entries) {
            buf.writeVarInt(entry.slot());
            buf.writeUtf(entry.name(), 256);
            buf.writeBytes(entry.hash());
            buf.writeUtf(entry.format(), 8);
            buf.writeVarLong(entry.size());
            buf.writeBoolean(entry.stereo());
        }
    }

    private static DiscCatalogPayload read(FriendlyByteBuf buf) {
        int protocol = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("too many discs: " + count);
        }
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int slot = buf.readVarInt();
            String name = buf.readUtf(256);
            byte[] hash = new byte[32];
            buf.readBytes(hash);
            entries.add(new Entry(slot, name, hash, buf.readUtf(8), buf.readVarLong(), buf.readBoolean()));
        }
        return new DiscCatalogPayload(protocol, List.copyOf(entries));
    }

    @Override
    public Type<DiscCatalogPayload> type() {
        return TYPE;
    }
}
