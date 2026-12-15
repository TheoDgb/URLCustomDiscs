package com.urlcustomdiscs.mod.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client mode, server to player: one piece of an audio file, sent in order from the start. */
public record AudioChunkPayload(byte[] hash, long totalSize, long offset, byte[] data) implements CustomPacketPayload {

    /** Well under the game's 1 MB limit for a message. */
    public static final int MAX_DATA = 128 * 1024;

    public static final Type<AudioChunkPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("urlcustomdiscs", "chunk"));
    public static final StreamCodec<FriendlyByteBuf, AudioChunkPayload> CODEC =
            CustomPacketPayload.codec(AudioChunkPayload::write, AudioChunkPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeBytes(hash);
        buf.writeVarLong(totalSize);
        buf.writeVarLong(offset);
        buf.writeByteArray(data);
    }

    private static AudioChunkPayload read(FriendlyByteBuf buf) {
        byte[] hash = new byte[32];
        buf.readBytes(hash);
        return new AudioChunkPayload(hash, buf.readVarLong(), buf.readVarLong(), buf.readByteArray(MAX_DATA));
    }

    @Override
    public Type<AudioChunkPayload> type() {
        return TYPE;
    }
}
