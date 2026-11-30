package com.urlcustomdiscs.tool;

import java.util.List;
import java.util.Optional;

/**
 * The external tools of the self-hosted mode, and where to download each one for each platform.
 *
 * <p>Sources: yt-dlp and Deno official GitHub releases; FFmpeg static builds by John Van Sickle for
 * Linux (they run on glibc and musl) and FFmpeg-Builds (formerly BtbN) for Windows. No reliable FFmpeg build exists for macOS:
 * there the admin installs it himself (e.g. {@code brew install ffmpeg}) and sets the path.
 */
public enum Tool {

    /** Converts audio. Its archive also contains ffprobe, which measures the duration. */
    FFMPEG("ffmpeg", List.of("ffmpeg", "ffprobe")),
    /** Downloads audio from YouTube, SoundCloud and most other sites. */
    YT_DLP("yt-dlp", List.of("yt-dlp")),
    /** JavaScript runtime that yt-dlp needs for YouTube. */
    DENO("deno", List.of("deno"));

    /** How a download is packed. RAW = the file is the executable itself. */
    public enum ArchiveType { RAW, ZIP, TAR_XZ }

    public enum HashAlgorithm {
        SHA256("SHA-256"), MD5("MD5");

        private final String javaName;

        HashAlgorithm(String javaName) {
            this.javaName = javaName;
        }

        public String javaName() {
            return javaName;
        }
    }

    /**
     * Where to get a tool.
     *
     * @param url          download URL (stable: always the latest build).
     * @param fileName     file name in the release, used to find its line in a checksum list.
     * @param type         how it is packed.
     * @param checksumUrl  file holding the expected hash.
     * @param hash         algorithm of that hash.
     */
    public record Download(String url, String fileName, ArchiveType type, String checksumUrl, HashAlgorithm hash) {
    }

    private static final String YT_DLP_BASE = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/";
    private static final String DENO_BASE = "https://github.com/denoland/deno/releases/latest/download/";
    private static final String FFMPEG_LINUX_BASE = "https://johnvansickle.com/ffmpeg/releases/";
    private static final String FFMPEG_WINDOWS_BASE = "https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases/download/latest/";

    private final String id;
    private final List<String> executables;

    Tool(String id, List<String> executables) {
        this.id = id;
        this.executables = executables;
    }

    /** Name used in config.yml, bin/ and messages. */
    public String id() {
        return id;
    }

    /** Executables the tool provides, without extension. The first one is the tool itself. */
    public List<String> executables() {
        return executables;
    }

    /** Empty when the plugin cannot install this tool on this platform. */
    public Optional<Download> download(Platform platform) {
        return Optional.ofNullable(switch (this) {
            case YT_DLP -> ytDlp(platform);
            case DENO -> deno(platform);
            case FFMPEG -> ffmpeg(platform);
        });
    }

    private static Download ytDlp(Platform p) {
        String file = switch (p.os()) {
            case WINDOWS -> switch (p.arch()) {
                case X64 -> "yt-dlp.exe";
                case ARM64 -> "yt-dlp_arm64.exe";
                case X86 -> "yt-dlp_x86.exe";
                default -> null;
            };
            case MACOS -> "yt-dlp_macos";
            case LINUX -> switch (p.arch()) {
                case X64 -> p.musl() ? "yt-dlp_musllinux" : "yt-dlp_linux";
                case ARM64 -> p.musl() ? "yt-dlp_musllinux_aarch64" : "yt-dlp_linux_aarch64";
                case ARM32 -> p.musl() ? null : "yt-dlp_linux_armv7l.zip";
                default -> null;
            };
            case OTHER -> null;
        };
        if (file == null) {
            return null;
        }
        ArchiveType type = file.endsWith(".zip") ? ArchiveType.ZIP : ArchiveType.RAW;
        return new Download(YT_DLP_BASE + file, file, type, YT_DLP_BASE + "SHA2-256SUMS", HashAlgorithm.SHA256);
    }

    private static Download deno(Platform p) {
        String target = switch (p.os()) {
            case WINDOWS -> switch (p.arch()) {
                case X64 -> "x86_64-pc-windows-msvc";
                case ARM64 -> "aarch64-pc-windows-msvc";
                default -> null;
            };
            case MACOS -> switch (p.arch()) {
                case X64 -> "x86_64-apple-darwin";
                case ARM64 -> "aarch64-apple-darwin";
                default -> null;
            };
            // Deno only publishes glibc builds for Linux.
            case LINUX -> p.musl() ? null : switch (p.arch()) {
                case X64 -> "x86_64-unknown-linux-gnu";
                case ARM64 -> "aarch64-unknown-linux-gnu";
                default -> null;
            };
            case OTHER -> null;
        };
        if (target == null) {
            return null;
        }
        String file = "deno-" + target + ".zip";
        return new Download(DENO_BASE + file, file, ArchiveType.ZIP, DENO_BASE + file + ".sha256sum", HashAlgorithm.SHA256);
    }

    private static Download ffmpeg(Platform p) {
        return switch (p.os()) {
            case LINUX -> {
                String arch = switch (p.arch()) {
                    case X64 -> "amd64";
                    case ARM64 -> "arm64";
                    case ARM32 -> "armhf";
                    case X86 -> "i686";
                    case OTHER -> null;
                };
                if (arch == null) {
                    yield null;
                }
                String file = "ffmpeg-release-" + arch + "-static.tar.xz";
                yield new Download(FFMPEG_LINUX_BASE + file, file, ArchiveType.TAR_XZ,
                        FFMPEG_LINUX_BASE + file + ".md5", HashAlgorithm.MD5);
            }
            case WINDOWS -> {
                String target = switch (p.arch()) {
                    case X64 -> "win64";
                    case ARM64 -> "winarm64";
                    default -> null;
                };
                if (target == null) {
                    yield null;
                }
                String file = "ffmpeg-master-latest-" + target + "-gpl-shared.zip";
                yield new Download(FFMPEG_WINDOWS_BASE + file, file, ArchiveType.ZIP,
                        FFMPEG_WINDOWS_BASE + "checksums.sha256", HashAlgorithm.SHA256);
            }
            case MACOS, OTHER -> null;
        };
    }
}
