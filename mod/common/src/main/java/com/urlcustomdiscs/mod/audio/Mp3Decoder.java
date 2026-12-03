package com.urlcustomdiscs.mod.audio;

import com.urlcustomdiscs.mod.audio.mp3.Sound;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** MP3 through JavaMP3 (MPEG-1 Layer I/II/III: 32, 44.1 and 48 kHz). */
final class Mp3Decoder implements PcmDecoder {

    private final Sound sound;
    private final int channels;
    private byte[] bytes = new byte[0];

    Mp3Decoder(Path file) throws IOException {
        if (!isMpeg1(file)) {
            throw new IOException("MP3 files at 16, 22 or 24 kHz are not supported: use a 32 kHz or higher MP3, "
                    + "or another format");
        }
        InputStream in = new BufferedInputStream(Files.newInputStream(file), 64 * 1024);
        try {
            this.sound = new Sound(in);
        } catch (IOException | RuntimeException e) {
            in.close();
            throw new IOException("not a readable MP3 file", e);
        }
        this.channels = sound.isStereo() ? 2 : 1;
    }

    /** MPEG-1 (32, 44.1, 48 kHz) from the first frame header, after an ID3v2 tag if any. */
    private static boolean isMpeg1(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            byte[] head = in.readNBytes(10);
            if (head.length == 10 && head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
                long tagSize = ((head[6] & 0x7F) << 21) | ((head[7] & 0x7F) << 14) | ((head[8] & 0x7F) << 7) | (head[9] & 0x7F);
                in.skipNBytes(tagSize + ((head[5] & 0x10) != 0 ? 10 : 0));
                head = new byte[0];
            }
            int previous = -1;
            // Search the first frame sync in the next 64 KB (and in the bytes already read).
            for (int i = 0; i < head.length + 64 * 1024; i++) {
                int current = i < head.length ? head[i] & 0xFF : in.read();
                if (current < 0) {
                    return true; // let the decoder report it
                }
                if (previous == 0xFF && (current & 0xE0) == 0xE0) {
                    return ((current >> 3) & 0x03) == 0x03;
                }
                previous = current;
            }
            return true;
        }
    }

    @Override
    public int sampleRate() {
        return sound.getSamplingFrequency();
    }

    @Override
    public int channels() {
        return channels;
    }

    @Override
    public int read(float[] out) throws IOException {
        int wanted = (out.length / channels) * channels * 2;
        if (bytes.length < wanted) {
            bytes = new byte[wanted];
        }
        int filled = 0;
        try {
            while (filled < wanted) {
                int read = sound.read(bytes, filled, wanted - filled);
                if (read <= 0) {
                    break;
                }
                filled += read;
            }
        } catch (RuntimeException e) {
            // JavaMP3 reports some unsupported streams (MPEG-2 at 22/24 kHz) this way.
            throw new IOException("unsupported MP3 data (" + e.getClass().getSimpleName() + ")", e);
        }
        filled -= filled % (channels * 2);
        if (filled == 0) {
            return -1;
        }
        int samples = filled / 2;
        for (int i = 0; i < samples; i++) {
            short value = (short) ((bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] << 8));
            out[i] = value / 32768f;
        }
        return samples;
    }

    @Override
    public void close() throws IOException {
        sound.close();
    }
}
