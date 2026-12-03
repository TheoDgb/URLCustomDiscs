package com.urlcustomdiscs.mod.audio;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Client mode audio files: OGG (Vorbis), MP3, WAV and FLAC, kept as they are (no conversion). Recognized by
 * their content, not their name.
 */
public final class AudioFiles {

    public enum Format {
        OGG("ogg"), MP3("mp3"), WAV("wav"), FLAC("flac");

        private final String extension;

        Format(String extension) {
            this.extension = extension;
        }

        public String extension() {
            return extension;
        }

        public static Optional<Format> fromExtension(String extension) {
            for (Format format : values()) {
                if (format.extension.equalsIgnoreCase(extension)) {
                    return Optional.of(format);
                }
            }
            return Optional.empty();
        }
    }

    /** What the server checked: the file plays, and how long it lasts. */
    public record Info(Format format, int sampleRate, int channels, double durationSeconds) {
    }

    private AudioFiles() {
    }

    /** The format from the first bytes of the file, empty if it is none of ours. */
    public static Optional<Format> detect(Path file) throws IOException {
        byte[] head = new byte[64];
        int length;
        try (InputStream in = Files.newInputStream(file)) {
            length = in.readNBytes(head, 0, head.length);
        }
        if (length >= 4 && startsWith(head, "OggS")) {
            return Optional.of(Format.OGG);
        }
        if (length >= 4 && startsWith(head, "fLaC")) {
            return Optional.of(Format.FLAC);
        }
        if (length >= 12 && startsWith(head, "RIFF") && head[8] == 'W' && head[9] == 'A' && head[10] == 'V' && head[11] == 'E') {
            return Optional.of(Format.WAV);
        }
        if (length >= 3 && startsWith(head, "ID3")) {
            return Optional.of(Format.MP3);
        }
        if (length >= 2 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0) {
            return Optional.of(Format.MP3);
        }
        return Optional.empty();
    }

    /**
     * Reads the whole file once: it must play on the players' side, and its length is measured. Blocking and
     * CPU-heavy for long MP3 and FLAC files: never on the server thread.
     *
     * @throws IOException with a message for the player when the file cannot be used.
     */
    public static Info probe(Path file) throws IOException {
        Format format = detect(file).orElseThrow(() -> new IOException("not an OGG, MP3, WAV or FLAC file"));
        if (format == Format.OGG) {
            return OggInfo.read(file);
        }
        try (PcmDecoder decoder = open(file, format)) {
            float[] buffer = new float[16384];
            long samples = 0;
            int read;
            while ((read = decoder.read(buffer)) >= 0) {
                samples += read;
            }
            long frames = samples / decoder.channels();
            if (frames == 0) {
                throw new IOException("the file contains no audio");
            }
            return new Info(format, decoder.sampleRate(), decoder.channels(), frames / (double) decoder.sampleRate());
        }
    }

    /** A decoder for MP3, WAV or FLAC (OGG is played by Minecraft's own decoder). */
    public static PcmDecoder open(Path file, Format format) throws IOException {
        return switch (format) {
            case MP3 -> new Mp3Decoder(file);
            case WAV -> new WavDecoder(file);
            case FLAC -> new FlacDecoder(file);
            case OGG -> throw new IOException("OGG files are decoded by Minecraft");
        };
    }

    private static boolean startsWith(byte[] bytes, String text) {
        for (int i = 0; i < text.length(); i++) {
            if (bytes[i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /** Length of an Ogg Vorbis file from its headers and last page, without decoding it. */
    private static final class OggInfo {

        static Info read(Path file) throws IOException {
            try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
                byte[] first = new byte[(int) Math.min(raf.length(), 64 * 1024)];
                raf.readFully(first);
                // First page: 27-byte header, segment table, then the identification packet.
                int segments = first[26] & 0xFF;
                int packet = 27 + segments;
                if (first.length < packet + 16 || first[packet] != 1 || !"vorbis".equals(
                        new String(first, packet + 1, 6, java.nio.charset.StandardCharsets.US_ASCII))) {
                    throw new IOException("only Ogg Vorbis is supported (not Opus or other Ogg audio)");
                }
                int channels = first[packet + 11] & 0xFF;
                int rate = (first[packet + 12] & 0xFF) | (first[packet + 13] & 0xFF) << 8
                        | (first[packet + 14] & 0xFF) << 16 | (first[packet + 15] & 0xFF) << 24;
                if (channels < 1 || channels > 2) {
                    throw new IOException(channels + " channels (only mono and stereo are supported)");
                }
                if (rate <= 0) {
                    throw new IOException("invalid Ogg Vorbis sample rate");
                }
                long granule = lastGranule(raf);
                if (granule <= 0) {
                    throw new IOException("the file contains no audio");
                }
                return new Info(Format.OGG, rate, channels, granule / (double) rate);
            }
        }

        /** The granule position (samples per channel so far) of the last page. */
        private static long lastGranule(RandomAccessFile raf) throws IOException {
            long length = raf.length();
            int window = (int) Math.min(length, 128 * 1024);
            byte[] tail = new byte[window];
            raf.seek(length - window);
            raf.readFully(tail);
            for (int i = window - 27; i >= 0; i--) {
                if (tail[i] == 'O' && tail[i + 1] == 'g' && tail[i + 2] == 'g' && tail[i + 3] == 'S') {
                    long granule = 0;
                    for (int b = 7; b >= 0; b--) {
                        granule = (granule << 8) | (tail[i + 6 + b] & 0xFF);
                    }
                    if (granule > 0) {
                        return granule;
                    }
                }
            }
            return -1;
        }
    }

    /** "mp3" for "Song.MP3", empty without an extension. */
    public static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
