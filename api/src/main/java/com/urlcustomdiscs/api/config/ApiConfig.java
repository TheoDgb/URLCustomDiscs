package com.urlcustomdiscs.api.config;

import java.util.Map;

/**
 * config.json, read once at startup. Every option has a default (see {@link ConfigLoader#defaults()}),
 * and options missing from the file are added to it at startup.
 *
 * @param http    where the API listens.
 * @param storage where the packs are hosted.
 * @param queue   how many jobs run at once and how many can wait.
 * @param limits  limits that do not depend on the plan.
 * @param plans   plan name → limits. Every server starts on {@code "free"}.
 * @param tools   FFmpeg and ffprobe: "auto" (downloaded and updated by the API) or a command / full path.
 * @param kofi    paid plans through Ko-fi memberships.
 * @param admin   routes for the API owner (/v3/admin/...).
 */
public record ApiConfig(Http http, Storage storage, Queue queue, Limits limits, Map<String, Plan> plans, Tools tools,
                        Kofi kofi, Admin admin) {

    public static final String FREE_PLAN = "free";
    public static final String PREMIUM_PLAN = "premium";

    /**
     * @param bind              address to listen on; "127.0.0.1" behind a reverse proxy on the same machine.
     * @param port              HTTP port.
     * @param trustForwardedFor true only behind a reverse proxy that sets X-Forwarded-For (nginx, Caddy...):
     *                          otherwise anyone could send a fake client address and dodge the rate limits.
     */
    public record Http(String bind, int port, boolean trustForwardedFor) {
    }

    /**
     * @param type   "local" (packs in a folder, served by the API itself: for tests) or "r2" (Cloudflare R2).
     * @param prefix folder for the packs inside the storage, so v3 packs never mix with older files.
     * @param local  settings of the local storage.
     * @param r2     settings of Cloudflare R2.
     */
    public record Storage(String type, String prefix, Local local, R2 r2) {

        /**
         * @param directory where the packs are written.
         * @param publicUrl address players download them from, i.e. this API's address
         *                  (e.g. "http://192.168.1.10:8080"). The API serves them under /files/.
         */
        public record Local(String directory, String publicUrl) {
        }

        /**
         * @param accountId       Cloudflare account id (in the R2 endpoint https://&lt;accountId&gt;.r2.cloudflarestorage.com).
         * @param accessKeyId     R2 API token, access key id.
         * @param secretAccessKey R2 API token, secret.
         * @param bucket          bucket name.
         * @param publicUrl       public address of the bucket: custom domain or https://pub-xxx.r2.dev.
         */
        public record R2(String accountId, String accessKeyId, String secretAccessKey, String bucket, String publicUrl) {
        }
    }

    /**
     * @param workers   jobs processed at the same time (each one runs FFmpeg and uploads packs).
     * @param maxQueued jobs that can wait; beyond that new jobs are refused until the queue goes down.
     */
    public record Queue(int workers, int maxQueued) {
    }

    /**
     * @param storageQuotaMegabytes    total size of all packs; jobs that would go beyond are refused.
     * @param jobsPerMinute            per server.
     * @param registrationsPerHour     per IP address.
     * @param inactiveDays             servers without any request for this long are deleted with their packs.
     * @param uploadExpiryMinutes      an uploaded file not used by a job within this time is deleted.
     * @param downloadTimeoutSeconds   for direct links.
     */
    public record Limits(long storageQuotaMegabytes, int jobsPerMinute, int registrationsPerHour, int inactiveDays,
                         int uploadExpiryMinutes, int downloadTimeoutSeconds) {
    }

    /**
     * @param maxDiscs           discs in the pack.
     * @param maxAudioMegabytes  size of the audio file sent or downloaded, before conversion.
     * @param maxDurationSeconds length of one disc.
     * @param maxPackMegabytes   size of each pack (Java, and Bedrock).
     * @param priority           higher goes first in the queue.
     */
    public record Plan(int maxDiscs, int maxAudioMegabytes, int maxDurationSeconds, int maxPackMegabytes, int priority) {

        public long maxAudioBytes() {
            return maxAudioMegabytes * 1024L * 1024L;
        }

        public long maxPackBytes() {
            return maxPackMegabytes * 1024L * 1024L;
        }
    }

    /** @param autoUpdate check for new FFmpeg builds at startup and every day ("auto" only). */
    public record Tools(String ffmpeg, String ffprobe, boolean autoUpdate) {
    }

    /**
     * @param enabled           accept Ko-fi webhooks on POST /v3/kofi/webhook.
     * @param verificationToken from Ko-fi (Settings → API → Webhooks): proves a webhook really comes from Ko-fi.
     * @param pageUrl           your Ko-fi page, shown by /customdisc premium (e.g. "https://ko-fi.com/yourname").
     * @param tiers             Ko-fi membership tier name → plan. Only these tiers give a plan: their price is
     *                          enforced by Ko-fi, unlike monthly tips (any amount), which give nothing.
     * @param daysPerPayment    each monthly payment extends the plan by this many days. Ko-fi never says when
     *                          someone stops paying, so a plan simply runs out when the payments stop.
     */
    public record Kofi(boolean enabled, String verificationToken, String pageUrl, Map<String, String> tiers,
                       int daysPerPayment) {
    }

    /** @param token secret for /v3/admin/... (Authorization: Bearer). Empty: admin routes disabled. */
    public record Admin(String token) {
    }

    public Plan plan(String name) {
        Plan plan = plans.get(name);
        return plan != null ? plan : plans.get(FREE_PLAN);
    }

    public long storageQuotaBytes() {
        return limits.storageQuotaMegabytes() * 1024L * 1024L;
    }
}
