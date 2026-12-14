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
    /** Some audio came out: a broken frame after that is the end of the file (truncated, or a tag after it). */
    private boolean decodedAudio;
    private boolean ended;

    Mp3Decoder(Path file) throws IOException {
        if (!isMpeg1(file)) {
            throw new IOException("MP3 files at 16, 22 or 24 kHz are not supported: use a 32 kHz or higher MP3, "
                + "or another format");
        }
        InputStream in = new BufferedInputStream(Files.newInputStream(file), 64 * 1024);
        try {
            // JavaMP3 does not know ID3v2 tags: it would look for audio inside them, and an album cover often
            // contains bytes that look like the start of an MP3 frame.
            skipId3v2Tags(in);
            this.sound = new Sound(in);
        } catch (IOException | RuntimeException e) {
            in.close();
            throw new IOException("not a readable MP3 file", e);
        }
        this.channels = sound.isStereo() ? 2 : 1;
    }

    /** Skips the ID3v2 tags at the start of the stream (song info, album cover...), if any. */
    private static void skipId3v2Tags(InputStream in) throws IOException {
        while (true) {
            in.mark(10);
            byte[] head = in.readNBytes(10);
            if (head.length < 10 || head[0] != 'I' || head[1] != 'D' || head[2] != '3') {
                in.reset();
                return;
            }
            long tagSize = ((head[6] & 0x7F) << 21) | ((head[7] & 0x7F) << 14) | ((head[8] & 0x7F) << 7) | (head[9] & 0x7F);
            in.skipNBytes(tagSize + ((head[5] & 0x10) != 0 ? 10 : 0));
        }
    }

    /** MPEG-1 (32, 44.1, 48 kHz) from the first frame header, after the ID3v2 tags if any. */
    private static boolean isMpeg1(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            skipId3v2Tags(in);
            int previous = -1;
            // Search the first frame sync in the next 64 KB.
            for (int i = 0; i < 64 * 1024; i++) {
                int current = in.read();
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
        if (ended) {
            return -1;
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
        } catch (IOException | RuntimeException e) {
            if (!decodedAudio && filled == 0) {
                // JavaMP3 reports some unsupported streams (MPEG-2 at 22/24 kHz) this way.
                throw e instanceof IOException io ? io
                    : new IOException("unsupported MP3 data (" + e.getClass().getSimpleName() + ")", e);
            }
            // A cut last frame or a tag after the audio (ID3v1, APE...): keep what was decoded.
            ended = true;
        }
        filled -= filled % (channels * 2);
        if (filled == 0) {
            return -1;
        }
        decodedAudio = true;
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
