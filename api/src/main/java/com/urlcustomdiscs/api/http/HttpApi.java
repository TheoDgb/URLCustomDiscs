package com.urlcustomdiscs.api.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.urlcustomdiscs.api.config.ApiConfig;
import com.urlcustomdiscs.api.db.ServerRecord;
import com.urlcustomdiscs.api.db.ServerRepository;
import com.urlcustomdiscs.api.db.SubscriptionRepository;
import com.urlcustomdiscs.api.job.Job;
import com.urlcustomdiscs.api.job.JobQueue;
import com.urlcustomdiscs.api.job.JobRequest;
import com.urlcustomdiscs.api.job.PackJson;
import com.urlcustomdiscs.api.job.UploadStore;
import com.urlcustomdiscs.api.kofi.KofiService;
import com.urlcustomdiscs.api.storage.LocalStorage;
import com.urlcustomdiscs.api.storage.PackStorage;
import com.urlcustomdiscs.api.util.RateLimiter;
import com.urlcustomdiscs.api.util.Tokens;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * The HTTP API, version 3. Every route but /v3/health and POST /v3/servers needs
 * {@code Authorization: Bearer <token>}. Errors are {@code {"error": {"code", "message", "details"}}}.
 *
 * <pre>
 * GET    /v3/health        → {"status": "ok", "version"}
 * POST   /v3/servers       → 201 {"token", ...same as GET /v3/servers/me}   (token shown only here)
 * GET    /v3/servers/me    → {"plan", "limits", "java", "bedrock", "discCount", "premium", "linkCode", "kofiUrl"}
 * DELETE /v3/servers/me    → 204, deletes the server and its packs
 * POST   /v3/servers/me/move-premium {"linkCode"} → moves this server's memberships to the server of the code
 * POST   /v3/servers/me/link-kofi {"email"} → links a new, not yet linked Ko-fi membership to this server
 * POST   /v3/uploads       raw audio file as body → 201 {"upload"}
 * POST   /v3/jobs          JobRequest JSON → 202 {"job", "state", "position"}
 * GET    /v3/jobs/{id}     → {"job", "state", "position"} + "result" when done, "error" when failed
 * POST   /v3/kofi/webhook  Ko-fi payments (checked with kofi.verificationToken)
 * GET    /v3/admin/payments           admin token: the last 100 payments
 * POST   /v3/admin/link  {"email", "linkCode"}  admin token: links a membership paid without the code
 * POST   /v3/admin/plan  {"linkCode", "plan"}   admin token: the server's plan when no membership is active
 * POST   /v3/admin/refund {"transactionId"}     admin token: a payment refunded on Ko-fi, its days taken back
 * POST   /v3/admin/grant {"transactionId", "email", "linkCode", "plan"?} admin token: a payment Ko-fi never delivered
 * POST   /v3/admin/gift  {"linkCode", "months" | "days", "plan"?, "note"?} admin token: free Premium
 * GET    /v3/admin/gifts              admin token: the last 100 gifts
 * POST   /v3/admin/gift/cancel {"giftId"}       admin token: takes a gift back
 * GET    /files/{key}      local storage only: the packs
 * </pre>
 */
public final class HttpApi {

    private final Supplier<ApiConfig> config;
    private final ServerRepository servers;
    private final PackStorage storage;
    private final UploadStore uploads;
    private final JobQueue queue;
    private final RateLimiter jobLimiter;
    private final RateLimiter registrationLimiter;
    private final SubscriptionRepository subscriptions;
    private final KofiService kofi;
    private final String version;
    private final Logger logger;
    private final AtomicLong sequence = new AtomicLong();
    private HttpServer server;

    public HttpApi(Supplier<ApiConfig> config, ServerRepository servers, PackStorage storage, UploadStore uploads,
                   JobQueue queue, RateLimiter jobLimiter, RateLimiter registrationLimiter,
                   SubscriptionRepository subscriptions, KofiService kofi, String version, Logger logger) {
        this.config = config;
        this.servers = servers;
        this.storage = storage;
        this.uploads = uploads;
        this.queue = queue;
        this.jobLimiter = jobLimiter;
        this.registrationLimiter = registrationLimiter;
        this.subscriptions = subscriptions;
        this.kofi = kofi;
        this.version = version;
        this.logger = logger;
    }

    public void start() throws IOException {
        ApiConfig.Http http = config.get().http();
        server = HttpServer.create(new InetSocketAddress(http.bind(), http.port()), 64);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v3/", this::handleApi);
        if (storage instanceof LocalStorage local) {
            server.createContext(LocalStorage.URL_PREFIX, exchange -> serveFile(exchange, local));
        }
        server.start();
        logger.info("Listening on {}:{}", http.bind(), http.port());
    }

    public void stop() {
        if (server != null) {
            server.stop(2);
        }
    }

    private void handleApi(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                route(exchange);
            } catch (ApiException e) {
                HttpExchanges.sendError(exchange, e);
            } catch (SQLException e) {
                logger.error("Database error on {} {}", exchange.getRequestMethod(), exchange.getRequestURI().getPath(), e);
                HttpExchanges.sendError(exchange, ApiException.internal());
            } catch (IOException e) {
                // Usually the client went away mid-request: nothing left to answer.
                logger.debug("I/O error on {}: {}", exchange.getRequestURI().getPath(), e.getMessage());
            } catch (RuntimeException e) {
                logger.error("Unexpected error on {} {}", exchange.getRequestMethod(), exchange.getRequestURI().getPath(), e);
                HttpExchanges.sendError(exchange, ApiException.internal());
            }
        }
    }

    private void route(HttpExchange exchange) throws IOException, ApiException, SQLException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        switch (path) {
            case "/v3/health" -> requireMethod(method, "GET", () -> health(exchange));
            case "/v3/servers" -> requireMethod(method, "POST", () -> register(exchange));
            case "/v3/servers/me" -> {
                switch (method) {
                    case "GET" -> describe(exchange);
                    case "DELETE" -> unregister(exchange);
                    default -> throw methodNotAllowed();
                }
            }
            case "/v3/servers/me/move-premium" -> requireMethod(method, "POST", () -> movePremium(exchange));
            case "/v3/servers/me/link-kofi" -> requireMethod(method, "POST", () -> linkKofi(exchange));
            case "/v3/uploads" -> requireMethod(method, "POST", () -> upload(exchange));
            case "/v3/jobs" -> requireMethod(method, "POST", () -> submitJob(exchange));
            case "/v3/kofi/webhook" -> requireMethod(method, "POST", () -> kofiWebhook(exchange));
            case "/v3/admin/payments" -> requireMethod(method, "GET", () -> adminPayments(exchange));
            case "/v3/admin/link" -> requireMethod(method, "POST", () -> adminLink(exchange));
            case "/v3/admin/plan" -> requireMethod(method, "POST", () -> adminPlan(exchange));
            case "/v3/admin/refund" -> requireMethod(method, "POST", () -> adminRefund(exchange));
            case "/v3/admin/grant" -> requireMethod(method, "POST", () -> adminGrant(exchange));
            case "/v3/admin/gift" -> requireMethod(method, "POST", () -> adminGift(exchange));
            case "/v3/admin/gifts" -> requireMethod(method, "GET", () -> adminGifts(exchange));
            case "/v3/admin/gift/cancel" -> requireMethod(method, "POST", () -> adminCancelGift(exchange));
            default -> {
                if (path.startsWith("/v3/jobs/")) {
                    String id = path.substring("/v3/jobs/".length());
                    requireMethod(method, "GET", () -> jobStatus(exchange, id));
                } else {
                    throw new ApiException(404, "NOT_FOUND", "Unknown route.");
                }
            }
        }
    }

    // ---- routes ----

    private void health(HttpExchange exchange) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("status", "ok");
        body.addProperty("version", version);
        body.addProperty("queued", queue.waitingCount());
        HttpExchanges.sendJson(exchange, 200, body);
    }

    private void register(HttpExchange exchange) throws IOException, ApiException, SQLException {
        ApiConfig current = config.get();
        String address = HttpExchanges.clientAddress(exchange, current.http().trustForwardedFor());
        if (!registrationLimiter.tryAcquire(address, current.limits().registrationsPerHour())) {
            throw new ApiException(429, "RATE_LIMITED", "Too many registrations from this address, try again later.");
        }
        String token = Tokens.newToken();
        ServerRecord created = servers.create(Tokens.hash(token), Tokens.newPublicId(), ApiConfig.FREE_PLAN, Instant.now());
        logger.info("New server {} registered from {}.", created.id(), address);
        JsonObject body = describeJson(created);
        body.addProperty("token", token);
        HttpExchanges.sendJson(exchange, 201, body);
    }

    private void describe(HttpExchange exchange) throws IOException, ApiException, SQLException {
        HttpExchanges.sendJson(exchange, 200, describeJson(authenticate(exchange)));
    }

    private void unregister(HttpExchange exchange) throws IOException, ApiException, SQLException {
        ServerRecord server = authenticate(exchange);
        if (queue.hasActive(server.id())) {
            throw new ApiException(409, "JOB_IN_PROGRESS", "Wait for the current job to finish.");
        }
        for (ServerRecord.StoredPack pack : new ServerRecord.StoredPack[]{server.javaPack(), server.bedrockPack()}) {
            if (pack != null) {
                storage.delete(pack.key());
            }
        }
        servers.delete(server.id());
        logger.info("Server {} unregistered itself.", server.id());
        exchange.sendResponseHeaders(204, -1);
    }

    private void upload(HttpExchange exchange) throws IOException, ApiException, SQLException {
        ServerRecord server = authenticate(exchange);
        ApiConfig.Plan plan = config.get().plan(server.effectivePlan(Instant.now()));
        Path file = uploads.newFile(server.id());
        try {
            HttpExchanges.readBodyToFile(exchange, file, plan.maxAudioBytes(), new ApiException(413, "AUDIO_TOO_LARGE",
                    "The audio file is larger than " + plan.maxAudioMegabytes() + " MB.",
                    Map.of("maxMegabytes", plan.maxAudioMegabytes())));
        } catch (ApiException | IOException e) {
            Files.deleteIfExists(file);
            throw e;
        }
        JsonObject body = new JsonObject();
        body.addProperty("upload", uploads.register(server.id(), file));
        HttpExchanges.sendJson(exchange, 201, body);
    }

    private void submitJob(HttpExchange exchange) throws IOException, ApiException, SQLException {
        ServerRecord server = authenticate(exchange);
        ApiConfig current = config.get();
        String planName = server.effectivePlan(Instant.now());
        ApiConfig.Plan plan = current.plan(planName);
        if (!jobLimiter.tryAcquire("server:" + server.id(), current.limits().jobsPerMinute())) {
            throw new ApiException(429, "RATE_LIMITED", "Too many requests, wait a minute.");
        }
        // The disc limit is checked by the job, which knows whether the list grows.
        JobRequest request = JobRequest.parse(HttpExchanges.readJson(exchange));

        String uploadId = request.audio().map(JobRequest.Audio::uploadId).orElse(null);
        Path uploaded = uploadId == null ? null : uploads.take(uploadId, server.id());
        Job job = new Job(Tokens.randomHex(8), server.id(), planName, plan.priority(), sequence.incrementAndGet(),
                request, uploaded);
        try {
            queue.submit(job);
        } catch (ApiException e) {
            if (uploaded != null) {
                uploads.giveBack(uploadId, server.id(), uploaded);
            }
            throw e;
        }
        HttpExchanges.sendJson(exchange, 202, jobJson(job));
    }

    private void jobStatus(HttpExchange exchange, String id) throws IOException, ApiException, SQLException {
        ServerRecord server = authenticate(exchange);
        Job job = queue.get(id)
                .filter(found -> found.serverId() == server.id())
                .orElseThrow(() -> new ApiException(404, "JOB_NOT_FOUND", "Unknown or expired job."));
        HttpExchanges.sendJson(exchange, 200, jobJson(job));
    }

    // ---- helpers ----

    /**
     * A server owner replaces a server by a new one: run on the old server (proof that the membership is
     * theirs) with the new server's code, so no new payment is needed. Renewals follow to the new server.
     */
    private void movePremium(HttpExchange exchange) throws IOException, ApiException, SQLException {
        ServerRecord from = authenticate(exchange);
        ServerRecord to = serverByCode(HttpExchanges.readJson(exchange));
        if (to.id() == from.id()) {
            throw new ApiException(400, "SAME_SERVER", "This is the code of this server: use the code of the new server.");
        }
        int moved = subscriptions.move(from.id(), to.id());
        if (moved == 0) {
            throw new ApiException(404, "NO_MEMBERSHIP", "This server has no Ko-fi membership to move.");
        }
        logger.info("Server {} moved {} membership(s) to server {}.", from.id(), moved, to.id());
        HttpExchanges.sendJson(exchange, 200, describeJson(servers.findById(from.id()).orElseThrow()));
    }

    /** A membership paid less than this long ago can be claimed with /customdisc premium link. */
    private static final Duration LINK_WINDOW = Duration.ofDays(7);
    private static final int LINK_ATTEMPTS_PER_HOUR = 10;

    /**
     * {@code /customdisc premium link <e-mail>}: Ko-fi sends no message with a membership payment, so the admin
     * of the server claims their new membership by its e-mail. Only a membership linked to no server can be
     * claimed; "nothing to claim" does not say whether the e-mail belongs to someone's membership.
     */
    private void linkKofi(HttpExchange exchange) throws IOException, ApiException, SQLException {
        ServerRecord server = authenticate(exchange);
        if (!registrationLimiter.tryAcquire("link:" + server.id(), LINK_ATTEMPTS_PER_HOUR)) {
            throw new ApiException(429, "RATE_LIMITED", "Too many attempts, try again in an hour.");
        }
        JsonObject request = HttpExchanges.readJson(exchange);
        String email = request.has("email") && request.get("email").isJsonPrimitive()
                ? request.get("email").getAsString().strip().toLowerCase(java.util.Locale.ROOT) : "";
        if (email.isEmpty() || !email.contains("@")) {
            throw new ApiException(400, "INVALID_REQUEST", "Give the e-mail of your Ko-fi account.");
        }
        switch (subscriptions.claim(email, server.id(), Instant.now(), LINK_WINDOW)) {
            case CLAIMED -> logger.info("Server {} linked the Ko-fi membership of {}.", server.id(), email);
            case ALREADY_THIS_SERVER -> {
                // Nothing to do: answer like a success.
            }
            case TOO_OLD -> throw new ApiException(410, "LINK_EXPIRED",
                    "This membership was paid more than 7 days ago: contact the URLCustomDiscs developer to link it.");
            case NOTHING_TO_CLAIM -> throw new ApiException(404, "NO_MEMBERSHIP",
                    "No running Ko-fi membership waiting to be linked for this e-mail.");
        }
        HttpExchanges.sendJson(exchange, 200, describeJson(servers.findById(server.id()).orElseThrow()));
    }

    private void kofiWebhook(HttpExchange exchange) throws IOException, ApiException, SQLException {
        kofi.handleWebhook(HttpExchanges.readText(exchange));
        // Ko-fi only needs a 200 to stop retrying.
        exchange.sendResponseHeaders(200, -1);
    }

    private void adminPayments(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonArray list = new JsonArray();
        for (SubscriptionRepository.Payment payment : subscriptions.recentPayments(100)) {
            JsonObject json = new JsonObject();
            json.addProperty("transactionId", payment.transactionId());
            json.addProperty("receivedAt", payment.receivedAt().toString());
            json.addProperty("email", payment.email());
            json.addProperty("amount", payment.amount() + " " + payment.currency());
            json.addProperty("type", payment.type());
            json.addProperty("tier", payment.tier());
            json.addProperty("message", payment.message());
            json.addProperty("server", payment.serverId());
            json.addProperty("outcome", payment.outcome());
            list.add(json);
        }
        JsonObject body = new JsonObject();
        body.add("payments", list);
        HttpExchanges.sendJson(exchange, 200, body);
    }

    private void adminLink(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonObject request = HttpExchanges.readJson(exchange);
        ServerRecord server = serverByCode(request);
        String email = request.has("email") ? request.get("email").getAsString().strip().toLowerCase(java.util.Locale.ROOT) : "";
        if (!email.contains("@") || !subscriptions.link(email, server.id())) {
            throw new ApiException(404, "NOT_FOUND", "No Ko-fi membership paid with this e-mail.");
        }
        logger.info("Admin linked the Ko-fi membership of {} to server {}.", email, server.id());
        HttpExchanges.sendJson(exchange, 200, describeJson(servers.findById(server.id()).orElseThrow()));
    }

    private void adminPlan(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonObject request = HttpExchanges.readJson(exchange);
        ServerRecord server = serverByCode(request);
        String plan = request.has("plan") ? request.get("plan").getAsString() : "";
        if (!config.get().plans().containsKey(plan)) {
            throw new ApiException(400, "INVALID_REQUEST", "Unknown plan. Plans: " + config.get().plans().keySet());
        }
        servers.setPlan(server.id(), plan);
        logger.info("Admin set the plan of server {} to {}.", server.id(), plan);
        HttpExchanges.sendJson(exchange, 200, describeJson(servers.findById(server.id()).orElseThrow()));
    }

    /**
     * A membership payment Ko-fi never delivered (API down longer than Ko-fi retries): the admin records it by
     * hand from the Ko-fi dashboard. {@code plan} defaults to "premium".
     */
    private void adminGrant(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonObject request = HttpExchanges.readJson(exchange);
        String transactionId = request.has("transactionId") ? request.get("transactionId").getAsString().strip() : "";
        String email = request.has("email") ? request.get("email").getAsString().strip().toLowerCase(java.util.Locale.ROOT) : "";
        String plan = request.has("plan") ? request.get("plan").getAsString().strip() : ApiConfig.PREMIUM_PLAN;
        if (transactionId.isEmpty() || !email.contains("@")) {
            throw new ApiException(400, "INVALID_REQUEST", "Give transactionId (from the Ko-fi dashboard), email and linkCode.");
        }
        if (!config.get().plans().containsKey(plan)) {
            throw new ApiException(400, "INVALID_REQUEST", "Unknown plan. Plans: " + config.get().plans().keySet());
        }
        ServerRecord server = serverByCode(request);
        if (!kofi.grant(transactionId, email, server, plan)) {
            throw new ApiException(409, "ALREADY_RECORDED", "This payment is already recorded (see /v3/admin/payments).");
        }
        HttpExchanges.sendJson(exchange, 200, describeJson(servers.findById(server.id()).orElseThrow()));
    }

    /** Most days one gift can give (10 years), against typing mistakes. */
    private static final int MAX_GIFT_DAYS = 3660;

    /**
     * Gives Premium for free: {@code months} (of kofi.daysPerPayment days, like a payment) or {@code days}.
     * Added to the end of the server's running Ko-fi membership, or else to a gift of the server. {@code plan}
     * defaults to "premium"; {@code note} is for the admin (who, why).
     */
    private void adminGift(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonObject request = HttpExchanges.readJson(exchange);
        ServerRecord server = serverByCode(request);
        int days;
        try {
            if (request.has("months")) {
                days = request.get("months").getAsInt() * config.get().kofi().daysPerPayment();
            } else if (request.has("days")) {
                days = request.get("days").getAsInt();
            } else {
                days = 0;
            }
        } catch (RuntimeException e) {
            days = 0;
        }
        if (days < 1 || days > MAX_GIFT_DAYS) {
            throw new ApiException(400, "INVALID_REQUEST", "Give \"months\" or \"days\" (at most " + MAX_GIFT_DAYS + " days).");
        }
        String plan = request.has("plan") ? request.get("plan").getAsString().strip() : ApiConfig.PREMIUM_PLAN;
        if (!config.get().plans().containsKey(plan)) {
            throw new ApiException(400, "INVALID_REQUEST", "Unknown plan. Plans: " + config.get().plans().keySet());
        }
        String note = request.has("note") ? request.get("note").getAsString().strip() : null;
        Instant until = subscriptions.gift(server.id(), days, plan, note == null || note.isEmpty() ? null : note, Instant.now());
        logger.info("Admin gave {} days of {} to server {} (now until {}){}.", days, plan, server.id(), until,
                note == null ? "" : ": " + note);
        HttpExchanges.sendJson(exchange, 200, describeJson(servers.findById(server.id()).orElseThrow()));
    }

    private void adminGifts(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonArray list = new JsonArray();
        for (SubscriptionRepository.Gift gift : subscriptions.recentGifts(100)) {
            JsonObject json = new JsonObject();
            json.addProperty("giftId", gift.id());
            json.addProperty("createdAt", gift.createdAt().toString());
            json.addProperty("server", gift.serverId());
            json.addProperty("linkCode", servers.findById(gift.serverId()).map(ServerRecord::linkCode).orElse(null));
            json.addProperty("days", gift.days());
            json.addProperty("plan", gift.plan());
            json.addProperty("note", gift.note());
            json.addProperty("addedTo", gift.heldBy() == null ? "gift" : "Ko-fi membership of " + gift.heldBy());
            json.addProperty("cancelledAt", gift.cancelledAt() == null ? null : gift.cancelledAt().toString());
            list.add(json);
        }
        JsonObject body = new JsonObject();
        body.add("gifts", list);
        HttpExchanges.sendJson(exchange, 200, body);
    }

    private void adminCancelGift(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonObject request = HttpExchanges.readJson(exchange);
        long giftId;
        try {
            giftId = request.get("giftId").getAsLong();
        } catch (RuntimeException e) {
            throw new ApiException(400, "INVALID_REQUEST", "Give \"giftId\" (see /v3/admin/gifts).");
        }
        switch (subscriptions.cancelGift(giftId, Instant.now())) {
            case NOT_FOUND -> throw new ApiException(404, "NOT_FOUND", "No gift with this id (see /v3/admin/gifts).");
            case ALREADY_CANCELLED -> throw new ApiException(409, "ALREADY_CANCELLED", "This gift is already cancelled.");
            case CANCELLED -> logger.info("Admin cancelled gift {}.", giftId);
        }
        JsonObject body = new JsonObject();
        body.addProperty("giftId", giftId);
        body.addProperty("cancelled", true);
        HttpExchanges.sendJson(exchange, 200, body);
    }

    /** Ko-fi sends nothing when a payment is refunded: the admin tells the API which one. */
    private void adminRefund(HttpExchange exchange) throws IOException, ApiException, SQLException {
        requireAdmin(exchange);
        JsonObject request = HttpExchanges.readJson(exchange);
        String transactionId = request.has("transactionId") ? request.get("transactionId").getAsString().strip() : "";
        int days = config.get().kofi().daysPerPayment();
        SubscriptionRepository.RefundResult result = subscriptions.refund(transactionId, days);
        if (result == SubscriptionRepository.RefundResult.NOT_FOUND) {
            throw new ApiException(404, "NOT_FOUND", "No payment with this transaction id (see /v3/admin/payments).");
        }
        if (result == SubscriptionRepository.RefundResult.ALREADY_REFUNDED) {
            throw new ApiException(409, "ALREADY_REFUNDED", "This payment is already marked as refunded.");
        }
        logger.info("Admin refunded Ko-fi payment {}{}.", transactionId,
                result == SubscriptionRepository.RefundResult.REFUNDED ? ", " + days + " days taken back" : " (it gave no plan)");
        JsonObject body = new JsonObject();
        body.addProperty("transactionId", transactionId);
        body.addProperty("daysTakenBack", result == SubscriptionRepository.RefundResult.REFUNDED ? days : 0);
        HttpExchanges.sendJson(exchange, 200, body);
    }

    private ServerRecord serverByCode(JsonObject request) throws ApiException, SQLException {
        String code = request.has("linkCode") ? request.get("linkCode").getAsString().strip().toUpperCase(java.util.Locale.ROOT) : "";
        return servers.findByLinkCode(code)
                .orElseThrow(() -> new ApiException(404, "NOT_FOUND", "No server has this code (shown by /customdisc premium)."));
    }

    private void requireAdmin(HttpExchange exchange) throws ApiException {
        String expected = config.get().admin().token();
        String given = HttpExchanges.bearerToken(exchange);
        if (expected.isBlank()) {
            throw new ApiException(404, "NOT_FOUND", "Unknown route.");
        }
        if (given == null || !java.security.MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(401, "INVALID_TOKEN", "Wrong admin token.");
        }
    }

    private ServerRecord authenticate(HttpExchange exchange) throws ApiException, SQLException {
        String token = HttpExchanges.bearerToken(exchange);
        if (token == null || !token.startsWith(Tokens.TOKEN_PREFIX)) {
            throw invalidToken();
        }
        ServerRecord server = servers.findByTokenHash(Tokens.hash(token)).orElseThrow(HttpApi::invalidToken);
        Instant now = Instant.now();
        // One write per hour is enough to know a server is still alive.
        if (Duration.between(server.lastUsedAt(), now).toMinutes() >= 60) {
            servers.touch(server.id(), now);
        }
        return server;
    }

    private JsonObject describeJson(ServerRecord server) throws SQLException {
        Instant now = Instant.now();
        String planName = server.effectivePlan(now);
        ApiConfig.Plan plan = config.get().plan(planName);
        JsonObject limits = limitsJson(plan);
        JsonObject body = new JsonObject();
        body.addProperty("plan", planName);
        body.add("limits", limits);
        body.add("java", PackJson.java(server.javaPack(), storage));
        body.add("bedrock", PackJson.bedrock(server.bedrockPack(), storage));
        body.addProperty("discCount", server.discCount());
        JsonObject premium = null;
        if (server.subscription() != null && server.subscription().isActive(now)) {
            premium = new JsonObject();
            premium.addProperty("plan", server.subscription().plan());
            premium.addProperty("until", server.subscription().paidUntil().toString());
        }
        body.add("premium", premium);
        ApiConfig.Kofi kofiSettings = config.get().kofi();
        if (kofiSettings.enabled()) {
            body.addProperty("linkCode", servers.linkCode(server.id(), KofiService::newLinkCode));
            body.addProperty("kofiUrl", kofiSettings.pageUrl());
            // What the Ko-fi tier gives, so /customdisc premium can show it (first tier of kofi.tiers).
            String offered = kofiSettings.tiers().values().stream().findFirst().orElse(ApiConfig.PREMIUM_PLAN);
            ApiConfig.Plan offer = config.get().plans().get(offered);
            body.add("offer", offer == null ? JsonNull.INSTANCE : limitsJson(offer));
        } else {
            body.add("linkCode", JsonNull.INSTANCE);
            body.add("kofiUrl", JsonNull.INSTANCE);
            body.add("offer", JsonNull.INSTANCE);
        }
        return body;
    }

    private static JsonObject limitsJson(ApiConfig.Plan plan) {
        JsonObject limits = new JsonObject();
        limits.addProperty("maxDiscs", plan.maxDiscs());
        limits.addProperty("maxAudioMegabytes", plan.maxAudioMegabytes());
        limits.addProperty("maxDurationSeconds", plan.maxDurationSeconds());
        limits.addProperty("maxPackMegabytes", plan.maxPackMegabytes());
        return limits;
    }

    private JsonObject jobJson(Job job) {
        JsonObject body = new JsonObject();
        body.addProperty("job", job.id());
        body.addProperty("state", job.state().name().toLowerCase(java.util.Locale.ROOT));
        if (job.state() == Job.State.QUEUED) {
            body.addProperty("position", queue.position(job));
        }
        if (job.state() == Job.State.DONE) {
            body.add("result", job.result());
        }
        if (job.state() == Job.State.FAILED) {
            body.add("error", HttpExchanges.errorJson(job.error()));
        }
        return body;
    }

    private static ApiException invalidToken() {
        return new ApiException(401, "INVALID_TOKEN", "Unknown token. Register the server again.");
    }

    private static ApiException methodNotAllowed() {
        return new ApiException(405, "METHOD_NOT_ALLOWED", "Method not allowed.");
    }

    @FunctionalInterface
    private interface Route {
        void handle() throws IOException, ApiException, SQLException;
    }

    private static void requireMethod(String method, String expected, Route route) throws IOException, ApiException, SQLException {
        if (!method.equals(expected)) {
            throw methodNotAllowed();
        }
        route.handle();
    }

    /** Local storage only: serves the packs like a CDN would. */
    private void serveFile(HttpExchange exchange, LocalStorage local) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("GET") && !exchange.getRequestMethod().equals("HEAD")) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            String key = URLDecoder.decode(exchange.getRequestURI().getRawPath().substring(LocalStorage.URL_PREFIX.length()),
                    StandardCharsets.UTF_8);
            Path file = local.file(key);
            if (file == null || !Files.isRegularFile(file)) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", key.endsWith(".zip") ? "application/zip" : "application/octet-stream");
            long size = Files.size(file);
            if (exchange.getRequestMethod().equals("HEAD")) {
                exchange.getResponseHeaders().set("Content-Length", String.valueOf(size));
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            exchange.sendResponseHeaders(200, size);
            try (OutputStream out = exchange.getResponseBody()) {
                Files.copy(file, out);
            }
        }
    }
}
