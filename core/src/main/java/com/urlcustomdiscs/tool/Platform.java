package com.urlcustomdiscs.tool;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The machine the server runs on, to pick the right tool builds.
 *
 * @param musl Linux with musl instead of glibc (Alpine, some Docker images): many builds do not run there.
 */
public record Platform(Os os, Arch arch, boolean musl) {

    public enum Os { WINDOWS, LINUX, MACOS, OTHER }

    public enum Arch { X64, ARM64, ARM32, X86, OTHER }

    public static Platform current() {
        Os os = os(System.getProperty("os.name", ""));
        return new Platform(os, arch(System.getProperty("os.arch", "")), os == Os.LINUX && isMusl());
    }

    @Override
    public String toString() {
        return os.name().toLowerCase(Locale.ROOT) + "-" + arch.name().toLowerCase(Locale.ROOT) + (musl ? "-musl" : "");
    }

    static Os os(String name) {
        String value = name.toLowerCase(Locale.ROOT);
        if (value.contains("win")) {
            return Os.WINDOWS;
        }
        if (value.contains("mac") || value.contains("darwin")) {
            return Os.MACOS;
        }
        if (value.contains("linux")) {
            return Os.LINUX;
        }
        return Os.OTHER;
    }

    static Arch arch(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64", "x64" -> Arch.X64;
            case "aarch64", "arm64" -> Arch.ARM64;
            case "arm", "armv7", "armv7l", "armhf", "aarch32" -> Arch.ARM32;
            case "x86", "i386", "i486", "i586", "i686" -> Arch.X86;
            default -> Arch.OTHER;
        };
    }

    /** musl's dynamic loader lives at /lib/ld-musl-&lt;arch&gt;.so.1. */
    private static boolean isMusl() {
        try (Stream<Path> files = Files.list(Path.of("/lib"))) {
            return files.anyMatch(file -> file.getFileName().toString().startsWith("ld-musl-"));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
