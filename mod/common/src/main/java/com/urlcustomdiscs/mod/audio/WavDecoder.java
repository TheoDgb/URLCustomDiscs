package com.urlcustomdiscs.mod.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** WAV through Java's own audio classes (8 to 32-bit PCM, float), converted to 16-bit. */
final class WavDecoder implements PcmDecoder {

    private final AudioInputStream stream;
    private final int channels;
    private final int sampleRate;
    private byte[] bytes = new byte[0];

    WavDecoder(Path file) throws IOException {
        InputStream in = new BufferedInputStream(Files.newInputStream(file), 64 * 1024);
        try {
            AudioInputStream source = AudioSystem.getAudioInputStream(in);
            AudioFormat format = source.getFormat();
            if (format.getChannels() < 1 || format.getChannels() > 2) {
                source.close();
                throw new IOException(format.getChannels() + " channels (only mono and stereo are supported)");
            }
            AudioFormat pcm16 = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, format.getSampleRate(), 16,
                    format.getChannels(), format.getChannels() * 2, format.getSampleRate(), false);
            this.stream = AudioSystem.getAudioInputStream(pcm16, source);
            this.channels = format.getChannels();
            this.sampleRate = Math.round(format.getSampleRate());
        } catch (UnsupportedAudioFileException | IllegalArgumentException e) {
            in.close();
            throw new IOException("not a readable WAV file (" + e.getMessage() + ")", e);
        } catch (IOException e) {
            in.close();
            throw e;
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

    @Override
    public int read(float[] out) throws IOException {
        int wanted = (out.length / channels) * channels * 2;
        if (bytes.length < wanted) {
            bytes = new byte[wanted];
        }
        int filled = 0;
        while (filled < wanted) {
            int read = stream.read(bytes, filled, wanted - filled);
            if (read <= 0) {
                break;
            }
            filled += read;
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
        stream.close();
    }
}
