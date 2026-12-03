package com.urlcustomdiscs.mod.audio;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A small FLAC decoder (mono and stereo, 4 to 32 bits), written for the mod from the format specification
 * (RFC 9639). Frame checksums are not verified: a damaged file plays with a glitch instead of stopping.
 */
final class FlacDecoder implements PcmDecoder {

    private final BitReader in;
    private final int sampleRate;
    private final int channels;
    private final int streamBitsPerSample;
    private final long totalSamples;

    /** The current frame, decoded, and how far it was read. */
    private int[][] block = new int[0][];
    private int blockSize;
    private int blockBits;
    private int position;
    private boolean ended;

    FlacDecoder(Path file) throws IOException {
        this.in = new BitReader(new BufferedInputStream(Files.newInputStream(file), 64 * 1024));
        try {
            if (in.readBits(32) != 0x664C6143L) { // "fLaC"
                throw new IOException("not a FLAC file");
            }
            int rate = 0;
            int channelCount = 0;
            int bits = 0;
            long total = 0;
            boolean streamInfo = false;
            boolean last = false;
            while (!last) {
                last = in.readBits(1) == 1;
                int type = (int) in.readBits(7);
                int length = (int) in.readBits(24);
                if (type == 0) {
                    in.readBits(16); // min block size
                    in.readBits(16); // max block size
                    in.readBits(24); // min frame size
                    in.readBits(24); // max frame size
                    rate = (int) in.readBits(20);
                    channelCount = (int) in.readBits(3) + 1;
                    bits = (int) in.readBits(5) + 1;
                    total = in.readBits(36);
                    in.skipBytes(16); // MD5
                    in.skipBytes(length - 34);
                    streamInfo = true;
                } else {
                    in.skipBytes(length);
                }
            }
            if (!streamInfo || rate == 0) {
                throw new IOException("FLAC file without stream information");
            }
            if (channelCount > 2) {
                throw new IOException(channelCount + " channels (only mono and stereo are supported)");
            }
            this.sampleRate = rate;
            this.channels = channelCount;
            this.streamBitsPerSample = bits;
            this.totalSamples = total;
        } catch (IOException | RuntimeException e) {
            in.close();
            throw e instanceof IOException io ? io : new IOException("not a readable FLAC file", e);
        }
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public int channels() {
        return channels;
    }

    /** Samples per channel announced by the file, 0 if unknown. */
    long totalSamples() {
        return totalSamples;
    }

    @Override
    public int read(float[] out) throws IOException {
        int written = 0;
        int frames = out.length / channels;
        while (written < frames * channels) {
            if (position >= blockSize) {
                if (ended || !readFrame()) {
                    ended = true;
                    break;
                }
            }
            float scale = 1f / (1L << (blockBits - 1));
            while (position < blockSize && written < frames * channels) {
                for (int c = 0; c < channels; c++) {
                    out[written++] = block[c][position] * scale;
                }
                position++;
            }
        }
        return written == 0 ? -1 : written;
    }

    /** False at the end of the file. */
    private boolean readFrame() throws IOException {
        in.alignToByte();
        int first = in.readByteOrEnd();
        if (first < 0) {
            return false;
        }
        int second = in.readByteOrEnd();
        if (second < 0) {
            return false;
        }
        // Sync code 0xFFF8 (fixed block size) or 0xFFF9 (variable).
        if (first != 0xFF || (second & 0xFE) != 0xF8) {
            throw new IOException("FLAC frame sync lost");
        }
        int blockSizeCode = (int) in.readBits(4);
        int sampleRateCode = (int) in.readBits(4);
        int channelAssignment = (int) in.readBits(4);
        int sampleSizeCode = (int) in.readBits(3);
        in.readBits(1);
        readCodedNumber();

        int size = switch (blockSizeCode) {
            case 1 -> 192;
            case 2, 3, 4, 5 -> 576 << (blockSizeCode - 2);
            case 6 -> (int) in.readBits(8) + 1;
            case 7 -> (int) in.readBits(16) + 1;
            case 8, 9, 10, 11, 12, 13, 14, 15 -> 256 << (blockSizeCode - 8);
            default -> throw new IOException("invalid FLAC block size");
        };
        switch (sampleRateCode) {
            case 12 -> in.readBits(8);
            case 13, 14 -> in.readBits(16);
            case 15 -> throw new IOException("invalid FLAC sample rate");
            default -> {
                // Given by the code or by the stream information.
            }
        }
        int bits = switch (sampleSizeCode) {
            case 0 -> streamBitsPerSample;
            case 1 -> 8;
            case 2 -> 12;
            case 4 -> 16;
            case 5 -> 20;
            case 6 -> 24;
            case 7 -> 32;
            default -> throw new IOException("invalid FLAC sample size");
        };
        in.readBits(8); // header CRC-8

        int frameChannels = channelAssignment <= 7 ? channelAssignment + 1 : 2;
        if (frameChannels != channels) {
            throw new IOException("FLAC channel count changes inside the file");
        }
        if (block.length != channels || block[0].length < size) {
            block = new int[channels][size];
        }
        for (int c = 0; c < channels; c++) {
            // The side channel needs one more bit.
            boolean side = (channelAssignment == 8 && c == 1) || (channelAssignment == 9 && c == 0)
                    || (channelAssignment == 10 && c == 1);
            readSubframe(block[c], size, bits + (side ? 1 : 0));
        }
        switch (channelAssignment) {
            case 8 -> { // left, side
                for (int i = 0; i < size; i++) {
                    block[1][i] = block[0][i] - block[1][i];
                }
            }
            case 9 -> { // side, right
                for (int i = 0; i < size; i++) {
                    block[0][i] = block[0][i] + block[1][i];
                }
            }
            case 10 -> { // mid, side
                for (int i = 0; i < size; i++) {
                    long side = block[1][i];
                    long mid = ((long) block[0][i] << 1) | (side & 1);
                    block[0][i] = (int) ((mid + side) >> 1);
                    block[1][i] = (int) ((mid - side) >> 1);
                }
            }
            default -> {
                // Independent channels.
            }
        }
        in.alignToByte();
        in.readBits(16); // frame CRC-16
        this.blockSize = size;
        this.blockBits = bits;
        this.position = 0;
        return true;
    }

    /** The frame or sample number, coded like UTF-8 (1 to 7 bytes). */
    private void readCodedNumber() throws IOException {
        int first = (int) in.readBits(8);
        int extra = 0;
        for (int mask = 0x80; (first & mask) != 0 && mask > 1; mask >>= 1) {
            extra++;
        }
        for (int i = 1; i < extra; i++) {
            in.readBits(8);
        }
    }

    private void readSubframe(int[] out, int size, int bits) throws IOException {
        if (in.readBits(1) != 0) {
            throw new IOException("invalid FLAC subframe");
        }
        int type = (int) in.readBits(6);
        int wasted = 0;
        if (in.readBits(1) == 1) {
            wasted = in.readUnary() + 1;
        }
        int effectiveBits = bits - wasted;
        if (type == 0) {
            int value = (int) in.readSigned(effectiveBits);
            for (int i = 0; i < size; i++) {
                out[i] = value;
            }
        } else if (type == 1) {
            for (int i = 0; i < size; i++) {
                out[i] = (int) in.readSigned(effectiveBits);
            }
        } else if (type >= 8 && type <= 12) {
            readFixed(out, size, effectiveBits, type - 8);
        } else if (type >= 32) {
            readLpc(out, size, effectiveBits, type - 31);
        } else {
            throw new IOException("invalid FLAC subframe type " + type);
        }
        if (wasted > 0) {
            for (int i = 0; i < size; i++) {
                out[i] <<= wasted;
            }
        }
    }

    private void readFixed(int[] out, int size, int bits, int order) throws IOException {
        for (int i = 0; i < order; i++) {
            out[i] = (int) in.readSigned(bits);
        }
        readResidual(out, size, order);
        for (int i = order; i < size; i++) {
            long prediction = switch (order) {
                case 0 -> 0;
                case 1 -> out[i - 1];
                case 2 -> 2L * out[i - 1] - out[i - 2];
                case 3 -> 3L * out[i - 1] - 3L * out[i - 2] + out[i - 3];
                default -> 4L * out[i - 1] - 6L * out[i - 2] + 4L * out[i - 3] - out[i - 4];
            };
            out[i] = (int) (out[i] + prediction);
        }
    }

    private void readLpc(int[] out, int size, int bits, int order) throws IOException {
        for (int i = 0; i < order; i++) {
            out[i] = (int) in.readSigned(bits);
        }
        int precision = (int) in.readBits(4) + 1;
        if (precision == 16) {
            throw new IOException("invalid FLAC predictor precision");
        }
        int shift = (int) in.readSigned(5);
        if (shift < 0) {
            throw new IOException("invalid FLAC predictor shift");
        }
        long[] coefficients = new long[order];
        for (int i = 0; i < order; i++) {
            coefficients[i] = in.readSigned(precision);
        }
        readResidual(out, size, order);
        for (int i = order; i < size; i++) {
            long sum = 0;
            for (int j = 0; j < order; j++) {
                sum += coefficients[j] * out[i - 1 - j];
            }
            out[i] = (int) (out[i] + (sum >> shift));
        }
    }

    /** Rice-coded residuals, written after the warm-up samples. */
    private void readResidual(int[] out, int size, int order) throws IOException {
        int method = (int) in.readBits(2);
        if (method > 1) {
            throw new IOException("invalid FLAC residual coding");
        }
        int parameterBits = method == 0 ? 4 : 5;
        int escape = method == 0 ? 15 : 31;
        int partitionOrder = (int) in.readBits(4);
        int partitions = 1 << partitionOrder;
        int perPartition = size >> partitionOrder;
        int index = order;
        for (int p = 0; p < partitions; p++) {
            int count = p == 0 ? perPartition - order : perPartition;
            if (count < 0) {
                throw new IOException("invalid FLAC partition");
            }
            int parameter = (int) in.readBits(parameterBits);
            if (parameter == escape) {
                int rawBits = (int) in.readBits(5);
                for (int i = 0; i < count; i++) {
                    out[index++] = rawBits == 0 ? 0 : (int) in.readSigned(rawBits);
                }
            } else {
                for (int i = 0; i < count; i++) {
                    long quotient = in.readUnary();
                    long value = (quotient << parameter) | (parameter == 0 ? 0 : in.readBits(parameter));
                    out[index++] = (int) ((value >>> 1) ^ -(value & 1));
                }
            }
        }
    }

    @Override
    public void close() throws IOException {
        in.close();
    }

    /** Reads bits most significant first. */
    private static final class BitReader {

        private final InputStream in;
        private long buffer;
        private int available;

        BitReader(InputStream in) {
            this.in = in;
        }

        long readBits(int count) throws IOException {
            if (count == 0) {
                return 0;
            }
            if (count > 32) {
                long high = readBits(count - 32);
                return (high << 32) | readBits(32);
            }
            while (available < count) {
                int next = in.read();
                if (next < 0) {
                    throw new EOFException("unexpected end of FLAC file");
                }
                buffer = (buffer << 8) | next;
                available += 8;
            }
            available -= count;
            return (buffer >>> available) & ((1L << count) - 1);
        }

        long readSigned(int count) throws IOException {
            long value = readBits(count);
            return (value << (64 - count)) >> (64 - count);
        }

        /** Counts zero bits up to the next one bit (consumed). */
        int readUnary() throws IOException {
            int zeros = 0;
            while (readBits(1) == 0) {
                zeros++;
            }
            return zeros;
        }

        void alignToByte() {
            available -= available % 8;
        }

        /** A whole byte at a byte boundary, -1 at the end of the file. */
        int readByteOrEnd() throws IOException {
            if (available >= 8) {
                available -= 8;
                return (int) ((buffer >>> available) & 0xFF);
            }
            return in.read();
        }

        void skipBytes(long count) throws IOException {
            alignToByte();
            while (count > 0 && available >= 8) {
                available -= 8;
                count--;
            }
            while (count > 0) {
                long skipped = in.skip(count);
                if (skipped <= 0) {
                    if (in.read() < 0) {
                        throw new EOFException("unexpected end of FLAC file");
                    }
                    skipped = 1;
                }
                count -= skipped;
            }
        }

        void close() throws IOException {
            in.close();
        }
    }
}
