package com.urlcustomdiscs.tool;

import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Extracts the tool archives: .zip (Java built-in) and .tar.xz (XZ library + a small tar reader).
 * Every entry is checked to stay inside the target folder ("zip slip").
 */
public final class ArchiveExtractor {

    private static final int BLOCK = 512;

    private ArchiveExtractor() {
    }

    public static void unzip(Path archive, Path target) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(archive)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                Path path = safeResolve(target, entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(path);
                } else {
                    Files.createDirectories(path.getParent());
                    Files.copy(zip, path);
                }
            }
        }
    }

    public static void untarXz(Path archive, Path target) throws IOException {
        try (InputStream in = new XZInputStream(new BufferedInputStream(Files.newInputStream(archive)))) {
            untar(in, target);
        }
    }

    /** Reads ustar / GNU tar: regular files and folders; long names from GNU 'L' and PAX headers. */
    static void untar(InputStream in, Path target) throws IOException {
        byte[] header = new byte[BLOCK];
        String nextName = null;
        while (readFully(in, header)) {
            if (isZeroBlock(header)) {
                return;
            }
            String name = string(header, 0, 100);
            if (string(header, 257, 5).equals("ustar")) {
                String prefix = string(header, 345, 155);
                if (!prefix.isEmpty()) {
                    name = prefix + "/" + name;
                }
            }
            long size = octal(header, 124, 12);
            char type = (char) header[156];

            switch (type) {
                case 'L' -> {
                    nextName = string(readData(in, size), 0, (int) size);
                    continue;
                }
                case 'x' -> {
                    String path = paxPath(readData(in, size));
                    if (path != null) {
                        nextName = path;
                    }
                    continue;
                }
                case 'g' -> {
                    readData(in, size);
                    continue;
                }
                default -> {
                    // handled below
                }
            }

            if (nextName != null) {
                name = nextName;
                nextName = null;
            }
            if (type == '0' || type == '\0' || type == '7') {
                Path path = safeResolve(target, name);
                Files.createDirectories(path.getParent());
                try (OutputStream out = Files.newOutputStream(path)) {
                    copy(in, out, size);
                }
                skip(in, padding(size));
            } else {
                if (type == '5') {
                    Files.createDirectories(safeResolve(target, name));
                }
                // Links and other special entries are not needed by the tools: skipped.
                skip(in, size + padding(size));
            }
        }
    }

    private static Path safeResolve(Path target, String name) throws IOException {
        Path root = target.toAbsolutePath().normalize();
        Path path = root.resolve(name).normalize();
        if (!path.startsWith(root)) {
            throw new IOException("Archive entry outside the target folder: " + name);
        }
        return path;
    }

    private static String paxPath(byte[] data) {
        // Records: "<length> <key>=<value>\n"
        String text = new String(data, StandardCharsets.UTF_8);
        for (String record : text.split("\n")) {
            int space = record.indexOf(' ');
            int equals = record.indexOf('=');
            if (space > 0 && equals > space && record.substring(space + 1, equals).equals("path")) {
                return record.substring(equals + 1);
            }
        }
        return null;
    }

    private static byte[] readData(InputStream in, long size) throws IOException {
        byte[] data = in.readNBytes((int) size);
        if (data.length != size) {
            throw new IOException("Truncated tar archive");
        }
        skip(in, padding(size));
        return data;
    }

    private static void copy(InputStream in, OutputStream out, long size) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long remaining = size;
        while (remaining > 0) {
            int read = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (read < 0) {
                throw new IOException("Truncated tar archive");
            }
            out.write(buffer, 0, read);
            remaining -= read;
        }
    }

    private static void skip(InputStream in, long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    throw new IOException("Truncated tar archive");
                }
                skipped = 1;
            }
            remaining -= skipped;
        }
    }

    private static long padding(long size) {
        return (BLOCK - size % BLOCK) % BLOCK;
    }

    private static boolean readFully(InputStream in, byte[] buffer) throws IOException {
        int read = in.readNBytes(buffer, 0, buffer.length);
        if (read == 0) {
            return false;
        }
        if (read != buffer.length) {
            throw new IOException("Truncated tar archive");
        }
        return true;
    }

    private static boolean isZeroBlock(byte[] block) {
        for (byte b : block) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static String string(byte[] data, int offset, int length) {
        int end = offset;
        while (end < offset + length && end < data.length && data[end] != 0) {
            end++;
        }
        return new String(data, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static long octal(byte[] data, int offset, int length) {
        String value = string(data, offset, length).trim();
        return value.isEmpty() ? 0 : Long.parseLong(value, 8);
    }
}
