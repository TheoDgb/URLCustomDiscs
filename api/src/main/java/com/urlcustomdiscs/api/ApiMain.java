package com.urlcustomdiscs.api;

import com.urlcustomdiscs.api.config.ApiConfig;
import com.urlcustomdiscs.api.config.ConfigLoader;
import com.urlcustomdiscs.api.db.Database;
import com.urlcustomdiscs.api.db.ServerRecord;
import com.urlcustomdiscs.api.db.ServerRepository;
import com.urlcustomdiscs.api.db.SubscriptionRepository;
import com.urlcustomdiscs.api.download.SafeDownloader;
import com.urlcustomdiscs.api.http.HttpApi;
import com.urlcustomdiscs.api.job.JobQueue;
import com.urlcustomdiscs.api.job.PackJob;
import com.urlcustomdiscs.api.job.UploadStore;
import com.urlcustomdiscs.api.kofi.KofiService;
import com.urlcustomdiscs.api.storage.LocalStorage;
import com.urlcustomdiscs.api.storage.PackStorage;
import com.urlcustomdiscs.api.storage.R2Storage;
import com.urlcustomdiscs.api.util.RateLimiter;
import com.urlcustomdiscs.audio.AudioConverter;
import com.urlcustomdiscs.tool.Platform;
import com.urlcustomdiscs.tool.Tool;
import com.urlcustomdiscs.tool.ToolManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * URLCustomDiscsAPI: builds and hosts the resource packs of servers in API mode.
 * Everything lives in the folder it is started from:
 * <pre>
 * config.json      settings (created at first start)
 * data/data.db     servers (SQLite)
 * data/uploads/    audio files waiting for their job
 * data/work/       temporary job folders
 * bin/             FFmpeg, when tools.ffmpeg is "auto"
 * storage/         packs, with the local storage only
 * </pre>
 */
public final class ApiMain {

    private ApiMain() {
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("org.slf4j.simpleLogger.showDateTime", "true");
        System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", "yyyy-MM-dd HH:mm:ss");
        System.setProperty("org.slf4j.simpleLogger.showThreadName", "false");
        System.setProperty("org.slf4j.simpleLogger.showShortLogName", "true");
        Logger logger = LoggerFactory.getLogger("URLCustomDiscsAPI");

        String version = ApiMain.class.getPackage().getImplementationVersion();
        version = version == null ? "dev" : version;
        logger.info("URLCustomDiscsAPI {} starting.", version);

        Path root = Path.of("").toAbsolutePath();
        ApiConfig config;
        try {
            config = ConfigLoader.load(root.resolve("config.json"));
        } catch (IOException e) {
            logger.error("Cannot start: {}", e.getMessage());
            System.exit(1);
            return;
        }
        ApiConfig finalConfig = config;

        Path data = root.resolve("data");
        Path work = data.resolve("work");
        PackJob.deleteRecursively(work);
        Files.createDirectories(work);

        Database database = new Database(data.resolve("data.db"));
        ServerRepository servers = new ServerRepository(database);
        SubscriptionRepository subscriptions = new SubscriptionRepository(database);
        KofiService kofi = new KofiService(() -> finalConfig, servers, subscriptions, logger);
        PackStorage storage = createStorage(config, root);
        logger.info("Packs stored in {}.", storage instanceof LocalStorage ? "a local folder (tests)" : "Cloudflare R2");

        ToolManager tools = new ToolManager(Platform.current(), root.resolve("bin"), work,
                () -> new ToolManager.Settings(Map.of(
                        "ffmpeg", finalConfig.tools().ffmpeg(),
                        "ffprobe", finalConfig.tools().ffprobe(),
                        // The API only converts: links are direct, never YouTube & co.
                        "yt-dlp", "unused",
                        "deno", "unused"), finalConfig.tools().autoUpdate()),
                logger);
        tools.prepare();
        AudioConverter converter = new AudioConverter(() -> new AudioConverter.Tools(
                tools.command(Tool.FFMPEG, "ffmpeg").orElse("ffmpeg"),
                tools.command(Tool.FFMPEG, "ffprobe").orElse("ffprobe")));

        SafeDownloader downloader = new SafeDownloader(Duration.ofSeconds(config.limits().downloadTimeoutSeconds()));
        PackJob processor = new PackJob(() -> finalConfig, servers, storage, tools, converter, downloader, work, logger);
        JobQueue queue = new JobQueue(config.queue().workers(), config.queue().maxQueued(), processor, logger);
        UploadStore uploads = new UploadStore(data.resolve("uploads"), Duration.ofMinutes(config.limits().uploadExpiryMinutes()));
        RateLimiter jobLimiter = new RateLimiter(Duration.ofMinutes(1));
        RateLimiter registrationLimiter = new RateLimiter(Duration.ofHours(1));

        HttpApi http = new HttpApi(() -> finalConfig, servers, storage, uploads, queue, jobLimiter, registrationLimiter,
                subscriptions, kofi, version, logger);
        http.start();

        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("maintenance").daemon().factory());
        scheduler.scheduleWithFixedDelay(() -> {
            uploads.deleteExpired();
            queue.cleanUp();
            jobLimiter.cleanUp();
            registrationLimiter.cleanUp();
        }, 1, 1, TimeUnit.MINUTES);
        scheduler.scheduleWithFixedDelay(() -> dailyMaintenance(finalConfig, servers, storage, tools, logger),
                1, 24, TimeUnit.HOURS);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.info("Stopping.");
            http.stop();
            scheduler.shutdownNow();
            queue.close();
            try {
                database.close();
            } catch (SQLException e) {
                logger.warn("Could not close the database: {}", e.getMessage());
            }
        }));
        logger.info("Ready.");
    }

    private static PackStorage createStorage(ApiConfig config, Path root) {
        ApiConfig.Storage storage = config.storage();
        if (storage.type().equals("r2")) {
            ApiConfig.Storage.R2 r2 = storage.r2();
            return new R2Storage(r2.accountId(), r2.accessKeyId(), r2.secretAccessKey(), r2.bucket(), r2.publicUrl());
        }
        return new LocalStorage(root.resolve(storage.local().directory()), storage.local().publicUrl());
    }

    /** Deletes servers nobody used for a long time, then updates FFmpeg if enabled. */
    private static void dailyMaintenance(ApiConfig config, ServerRepository servers, PackStorage storage,
                                         ToolManager tools, Logger logger) {
        try {
            Instant limit = Instant.now().minus(Duration.ofDays(config.limits().inactiveDays()));
            for (ServerRecord server : servers.inactiveSince(limit)) {
                for (ServerRecord.StoredPack pack : new ServerRecord.StoredPack[]{server.javaPack(), server.bedrockPack()}) {
                    if (pack != null) {
                        storage.delete(pack.key());
                    }
                }
                servers.delete(server.id());
                logger.info("Server {} deleted after {} days without use.", server.id(), config.limits().inactiveDays());
            }
        } catch (SQLException | IOException e) {
            logger.error("Could not clean up inactive servers.", e);
        }
        if (config.tools().autoUpdate()) {
            ToolManager.UpdateReport report = tools.update();
            report.updated().forEach(tool -> logger.info("{} updated.", tool.id()));
            report.failures().forEach((tool, reason) -> logger.warn("Could not update {}: {}", tool.id(), reason));
        }
    }
}
