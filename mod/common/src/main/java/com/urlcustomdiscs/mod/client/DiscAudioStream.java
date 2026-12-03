package com.urlcustomdiscs.mod.client;

import com.urlcustomdiscs.mod.audio.AudioFiles;
import com.urlcustomdiscs.mod.audio.PcmDecoder;
import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.client.sounds.FloatSampleSource;
import net.minecraft.client.sounds.JOrbisAudioStream;

import javax.sound.sampled.AudioFormat;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A cached disc file played by Minecraft's sound engine, decoded as it plays. OGG goes through Minecraft's own
 * decoder, MP3, WAV and FLAC through the mod's. The channels follow the disc's mode: mono plays from the jukebox,
 * stereo is heard the same everywhere (as with the resource pack).
 */
abstract class DiscAudioStream implements FloatSampleSource {

    private static final int FRAMES_PER_CHUNK = 4096;

    protected final int targetChannels;

    private DiscAudioStream(int targetChannels) {
        this.targetChannels = targetChannels;
    }

    static FloatSampleSource open(Path file, AudioFiles.Format format, int targetChannels) throws IOException {
        if (format == AudioFiles.Format.OGG) {
            return new Ogg(new JOrbisAudioStream(new BufferedInputStream(Files.newInputStream(file), 64 * 1024)),
                    targetChannels);
        }
        return new Decoded(AudioFiles.open(file, format), targetChannels);
    }

    /** For a file not downloaded yet: a tenth of a second of silence (an empty stream upsets the sound engine). */
    static FloatSampleSource silence() {
        return new FloatSampleSource() {
            private boolean done;

            @Override
            public boolean readChunk(FloatConsumer output) {
                if (done) {
                    return false;
                }
                for (int i = 0; i < 4410; i++) {
                    output.accept(0f);
                }
                done = true;
                return true;
            }

            @Override
            public AudioFormat getFormat() {
                return new AudioFormat(44100, 16, 1, true, false);
            }

            @Override
            public void close() {
            }
        };
    }

    /** Writes one frame of {@code channels} samples, as {@link #targetChannels} samples. */
    protected final void emit(float[] samples, int index, int channels, FloatConsumer output) {
        if (channels == targetChannels) {
            for (int c = 0; c < channels; c++) {
                output.accept(samples[index + c]);
            }
        } else if (targetChannels == 1) {
            output.accept((samples[index] + samples[index + 1]) * 0.5f);
        } else {
            output.accept(samples[index]);
            output.accept(samples[index]);
        }
    }

    /** MP3, WAV, FLAC. */
    private static final class Decoded extends DiscAudioStream {

        private final PcmDecoder decoder;
        private final float[] buffer;
        private final AudioFormat format;

        Decoded(PcmDecoder decoder, int targetChannels) {
            super(targetChannels);
            this.decoder = decoder;
            this.buffer = new float[FRAMES_PER_CHUNK * decoder.channels()];
            this.format = new AudioFormat(decoder.sampleRate(), 16, targetChannels, true, false);
        }

        @Override
        public boolean readChunk(FloatConsumer output) throws IOException {
            int read = decoder.read(buffer);
            if (read < 0) {
                return false;
            }
            int channels = decoder.channels();
            for (int i = 0; i + channels <= read; i += channels) {
                emit(buffer, i, channels, output);
            }
            return true;
        }

        @Override
        public AudioFormat getFormat() {
            return format;
        }

        @Override
        public void close() throws IOException {
            decoder.close();
        }
    }

    /** OGG Vorbis through Minecraft's decoder, with the channels adapted. */
    private static final class Ogg extends DiscAudioStream {

        private final JOrbisAudioStream source;
        private final int sourceChannels;
        private final AudioFormat format;
        private final float[] frame = new float[2];
        private int filled;

        Ogg(JOrbisAudioStream source, int targetChannels) {
            super(targetChannels);
            this.source = source;
            this.sourceChannels = source.getFormat().getChannels();
            this.format = new AudioFormat(source.getFormat().getSampleRate(), 16, targetChannels, true, false);
        }

        @Override
        public boolean readChunk(FloatConsumer output) throws IOException {
            if (sourceChannels == targetChannels) {
                return source.readChunk(output);
            }
            return source.readChunk(sample -> {
                frame[filled++] = sample;
                if (filled == sourceChannels) {
                    emit(frame, 0, sourceChannels, output);
                    filled = 0;
                }
            });
        }

        @Override
        public AudioFormat getFormat() {
            return format;
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }
}
