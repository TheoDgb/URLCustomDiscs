package com.urlcustomdiscs.tool;

import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/**
 * Self-hosted tools: where each one is, installing and updating the ones set to "auto" in config.yml.
 *
 * <p>Work that runs the tools goes through {@link #use}: an update never replaces a tool while it runs
 * (on Windows a running program cannot be replaced at all). Network and disk work: background threads only.
 */
public final class ToolManager {

    public static final String AUTO = "auto";

    /** From config.yml: for each executable ("ffmpeg", "ffprobe", "yt-dlp", "deno"), "auto" or a command / path. */
    public record Settings(Map<String, String> commands, boolean autoUpdate) {
        public String command(String executable) {
            return commands.getOrDefault(executable, AUTO);
        }
    }

    /**
     * @param command         what is run, null if unavailable.
     * @param version         reported by the tool itself, null if it did not answer.
     * @param updateAvailable null when unknown or not applicable.
     * @param problem         why it cannot be used, null if it can.
     */
    public record Status(Tool tool, boolean managed, String command, String version, Boolean updateAvailable, String problem) {
    }

    /** @param failures tool → reason. */
    public record UpdateReport(List<Tool> updated, Map<Tool, String> failures) {
    }

    @FunctionalInterface
    public interface ToolWork<T, X extends Exception> {
        T run() throws X;
    }

    private static final Duration VERSION_TIMEOUT = Duration.ofSeconds(30);

    private final Platform platform;
    private final ToolInstaller installer;
    private final ToolVersions versions;
    private final Path binDir;
    private final Path tempDir;
    private final Supplier<Settings> settings;
    private final Logger logger;
    private final Map<Tool, Map<String, Path>> installed = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private volatile boolean preparing;

    public ToolManager(Platform platform, Path binDir, Path tempDir, Supplier<Settings> settings, Logger logger) {
        this.platform = platform;
        this.installer = new ToolInstaller(platform);
        this.versions = new ToolVersions(binDir.resolve("versions.json"));
        this.binDir = binDir;
        this.tempDir = tempDir;
        this.settings = settings;
        this.logger = logger;
    }

    public Platform platform() {
        return platform;
    }

    /** True while the startup installation runs: creations should wait. */
    public boolean isPreparing() {
        return preparing;
    }

    public boolean isManaged(Tool tool) {
        return AUTO.equalsIgnoreCase(settings.get().command(tool.executables().getFirst()));
    }

    /** Command to start an executable of a tool ("ffprobe" for FFMPEG...), empty if unavailable. */
    public Optional<String> command(Tool tool, String executable) {
        String configured = settings.get().command(executable);
        if (!AUTO.equalsIgnoreCase(configured)) {
            return Optional.of(configured);
        }
        return Optional.ofNullable(installed.getOrDefault(tool, Map.of()).get(executable))
                .map(path -> path.toAbsolutePath().toString());
    }

    public Optional<String> command(Tool tool) {
        return command(tool, tool.executables().getFirst());
    }

    /** Runs work that uses the tools. Several can run at once; an update waits for them. */
    public <T, X extends Exception> T use(ToolWork<T, X> work) throws X {
        lock.readLock().lock();
        try {
            return work.run();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** At startup: finds the installed tools, installs the missing ones and, if enabled, updates them. */
    public void prepare() {
        preparing = true;
        try {
            versions.load();
            for (Tool tool : Tool.values()) {
                if (!isManaged(tool)) {
                    continue;
                }
                try {
                    installed.put(tool, installer.locate(tool, binDir.resolve(tool.id())));
                } catch (IOException notInstalled) {
                    installed.remove(tool);
                }
                if (tool.download(platform).isEmpty()) {
                    logger.warn("{} cannot be installed automatically on {}. Install it yourself and set "
                            + "tools.{} in config.yml to its path.", tool.id(), platform, tool.id());
                    continue;
                }
                try {
                    if (!installed.containsKey(tool)) {
                        install(tool);
                    } else if (settings.get().autoUpdate()) {
                        updateIfAvailable(tool);
                    }
                } catch (IOException e) {
                    logger.error("Could not install {}: {}", tool.id(), e.getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        } finally {
            preparing = false;
        }
    }

    /** What /customdisc tools check shows. Contacts the download sites. */
    public List<Status> check() {
        List<Status> statuses = new ArrayList<>();
        for (Tool tool : Tool.values()) {
            boolean managed = isManaged(tool);
            String command = command(tool).orElse(null);
            String version = command == null ? null : version(tool, command);

            if (!managed) {
                statuses.add(new Status(tool, false, command, version, null, version == null ? "not found" : null));
                continue;
            }
            Optional<Tool.Download> download = tool.download(platform);
            if (download.isEmpty()) {
                statuses.add(new Status(tool, true, null, null, null, "not available for " + platform));
                continue;
            }
            if (!installed.containsKey(tool)) {
                statuses.add(new Status(tool, true, null, null, null, "not installed"));
                continue;
            }
            Boolean updateAvailable = null;
            try {
                String latest = installer.latestMarker(download.get());
                updateAvailable = !Objects.equals(latest, versions.get(tool).map(ToolVersions.Entry::marker).orElse(null));
            } catch (IOException e) {
                logger.warn("Could not check for {} updates: {}", tool.id(), e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            statuses.add(new Status(tool, true, command, version, updateAvailable, version == null ? "does not start" : null));
        }
        return statuses;
    }

    /** What /customdisc tools update does: installs every available update (and missing tools). */
    public UpdateReport update() {
        List<Tool> updated = new ArrayList<>();
        Map<Tool, String> failures = new LinkedHashMap<>();
        for (Tool tool : Tool.values()) {
            if (!isManaged(tool) || tool.download(platform).isEmpty()) {
                continue;
            }
            try {
                boolean changed = installed.containsKey(tool) ? updateIfAvailable(tool) : install(tool);
                if (changed) {
                    updated.add(tool);
                }
            } catch (IOException e) {
                failures.put(tool, e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return new UpdateReport(updated, failures);
    }

    private boolean updateIfAvailable(Tool tool) throws IOException, InterruptedException {
        Tool.Download download = tool.download(platform).orElseThrow();
        String latest = installer.latestMarker(download);
        String current = versions.get(tool).map(ToolVersions.Entry::marker).orElse(null);
        if (Objects.equals(latest, current)) {
            return false;
        }
        logger.info("Updating {}...", tool.id());
        return install(tool, download, latest);
    }

    private boolean install(Tool tool) throws IOException, InterruptedException {
        Tool.Download download = tool.download(platform).orElseThrow();
        String marker;
        try {
            marker = installer.latestMarker(download);
        } catch (IOException e) {
            marker = null; // still install; the next check will just reinstall once
        }
        logger.info("Installing {} for {}...", tool.id(), platform);
        return install(tool, download, marker);
    }

    private boolean install(Tool tool, Tool.Download download, String marker) throws IOException, InterruptedException {
        lock.writeLock().lock();
        try {
            installed.put(tool, installer.install(tool, download, binDir.resolve(tool.id()), tempDir));
            versions.put(tool, new ToolVersions.Entry(marker, Instant.now().toString()));
        } finally {
            lock.writeLock().unlock();
        }
        logger.info("{} ready: {}", tool.id(), Optional.ofNullable(version(tool, command(tool).orElse(""))).orElse("installed"));
        return true;
    }

    /** Version as the tool prints it, or null if it does not start. */
    private String version(Tool tool, String command) {
        if (command.isBlank()) {
            return null;
        }
        try {
            ProcessRunner.Result result = ProcessRunner.run(
                    List.of(command, tool == Tool.FFMPEG ? "-version" : "--version"), VERSION_TIMEOUT, tempDir);
            if (!result.succeeded() || result.output().isBlank()) {
                return null;
            }
            String firstLine = result.output().strip().lines().findFirst().orElse("");
            String[] words = firstLine.split("\\s+");
            return switch (tool) {
                // "ffmpeg version 7.0.2-static https://..." and "deno 2.9.8 (stable, release, ...)"
                case FFMPEG -> words.length >= 3 ? words[2] : firstLine;
                case DENO -> words.length >= 2 ? words[1] : firstLine;
                case YT_DLP -> firstLine;
            };
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
