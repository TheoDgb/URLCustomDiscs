package com.urlcustomdiscs.mod.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Client mode, player to server: the audio files (by SHA-256) the player does not have yet. */
public record AudioRequestPayload(List<byte[]> hashes) implements CustomPacketPayload {

    public static final int MAX_HASHES = DiscCatalogPayload.MAX_ENTRIES;

    public static final Type<AudioRequestPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("urlcustomdiscs", "request"));
    public static final StreamCodec<FriendlyByteBuf, AudioRequestPayload> CODEC =
            CustomPacketPayload.codec(AudioRequestPayload::write, AudioRequestPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(hashes.size());
        hashes.forEach(buf::writeBytes);
    }

    private static AudioRequestPayload read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_HASHES) {
            throw new IllegalArgumentException("too many files requested: " + count);
        }
        List<byte[]> hashes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            byte[] hash = new byte[32];
            buf.readBytes(hash);
            hashes.add(hash);
        }
        return new AudioRequestPayload(List.copyOf(hashes));
    }

    @Override
    public Type<AudioRequestPayload> type() {
        return TYPE;
    }
}
