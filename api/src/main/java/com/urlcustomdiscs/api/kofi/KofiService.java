package com.urlcustomdiscs.api.kofi;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.urlcustomdiscs.api.config.ApiConfig;
import com.urlcustomdiscs.api.db.ServerRecord;
import com.urlcustomdiscs.api.db.ServerRepository;
import com.urlcustomdiscs.api.db.SubscriptionRepository;
import com.urlcustomdiscs.api.http.ApiException;
import org.slf4j.Logger;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ko-fi webhooks: every membership payment extends the plan of the server it is linked to.
 *
 * <p>Linking: Ko-fi sends no message with a membership payment, so a first payment arrives "not linked yet";
 * the server admin then runs {@code /customdisc premium link <Ko-fi e-mail>} (see SubscriptionRepository#claim).
 * Later payments are matched by the Ko-fi e-mail. A server code in the message (UCD-XXXX-XXXX) is still used
 * if Ko-fi ever sends one. Ko-fi never says when a membership stops, so a plan lasts {@code daysPerPayment}
 * days after each payment.
 * Only membership tiers listed in kofi.tiers give a plan (Ko-fi enforces their price); donations, monthly tips
 * and shop orders are recorded but give nothing. A payment for a server never removes another membership from it.
 */
public final class KofiService {

    /** No 0/O or 1/I: the code is typed by hand into Ko-fi. */
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Pattern CODE = Pattern.compile("UCD-[A-Z0-9]{4}-[A-Z0-9]{4}", Pattern.CASE_INSENSITIVE);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Supplier<ApiConfig> config;
    private final ServerRepository servers;
    private final SubscriptionRepository subscriptions;
    private final Logger logger;

    public KofiService(Supplier<ApiConfig> config, ServerRepository servers, SubscriptionRepository subscriptions, Logger logger) {
        this.config = config;
        this.servers = servers;
        this.subscriptions = subscriptions;
        this.logger = logger;
    }

    public static String newLinkCode() {
        StringBuilder code = new StringBuilder("UCD-");
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                code.append('-');
            }
            code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** Handles a webhook body ({@code data=<json>}, form-encoded, as Ko-fi sends it). */
    public void handleWebhook(String body) throws ApiException, SQLException {
        ApiConfig.Kofi settings = config.get().kofi();
        if (!settings.enabled()) {
            throw new ApiException(404, "NOT_FOUND", "Unknown route.");
        }
        JsonObject data = parse(body);
        if (!constantTimeEquals(text(data, "verification_token"), settings.verificationToken())) {
            logger.warn("Ko-fi webhook refused: wrong verification token.");
            throw new ApiException(401, "INVALID_TOKEN", "Wrong verification token.");
        }

        String transactionId = text(data, "kofi_transaction_id");
        if (transactionId.isEmpty()) {
            transactionId = text(data, "message_id");
        }
        if (transactionId.isEmpty()) {
            throw new ApiException(400, "INVALID_REQUEST", "No transaction id.");
        }
        if (subscriptions.paymentExists(transactionId)) {
            return; // Ko-fi sends again when it did not get our answer in time
        }

        Instant now = Instant.now();
        String email = text(data, "email").strip().toLowerCase(Locale.ROOT);
        String type = text(data, "type");
        String tier = text(data, "tier_name");
        String message = text(data, "message");
        boolean membership = bool(data, "is_subscription_payment") || type.equalsIgnoreCase("Subscription");
        SubscriptionRepository.Payment base = new SubscriptionRepository.Payment(transactionId, now, email,
                text(data, "amount"), text(data, "currency"), type, tier.isEmpty() ? null : tier, membership,
                message.isEmpty() ? null : message, null, "");

        if (!membership || email.isEmpty()) {
            subscriptions.recordPayment(withOutcome(base, null, "no plan (not a membership)"));
            logger.info("Ko-fi {} of {} {} received (no plan change).", type, base.amount(), base.currency());
            return;
        }

        // Only a membership tier listed in kofi.tiers gives a plan: Ko-fi enforces its price. A monthly tip
        // (no tier, any amount) or an unknown tier gives nothing.
        String plan = settings.tiers().get(tier);
        if (plan == null) {
            subscriptions.recordPayment(withOutcome(base, null, tier.isEmpty()
                    ? "no plan (monthly tip, not a membership tier)" : "no plan (tier not in kofi.tiers)"));
            logger.warn("Ko-fi monthly payment from {} ({} {}, tier '{}') gives no plan: only the tiers of kofi.tiers do.",
                    email, base.amount(), base.currency(), tier);
            return;
        }
        Optional<ServerRecord> byCode = findCode(message);
        Optional<SubscriptionRepository.Subscription> existing = subscriptions.findByEmail(email);
        Long serverId = byCode.map(ServerRecord::id).orElse(existing.map(SubscriptionRepository.Subscription::serverId).orElse(null));

        // Paid early or late: the new period starts at the end of the current one, or now if it is over.
        Instant start = existing.map(SubscriptionRepository.Subscription::paidUntil).filter(now::isBefore).orElse(now);
        Instant paidUntil = start.plus(Duration.ofDays(settings.daysPerPayment()));

        String outcome = byCode.isPresent() ? "linked by code" : serverId != null ? "renewed" : "not linked yet";
        subscriptions.applyMembershipPayment(withOutcome(base, serverId, outcome), plan, paidUntil, byCode.map(ServerRecord::id).orElse(null));
        if (serverId == null) {
            logger.info("Ko-fi membership payment from {}, waiting for /customdisc premium link on their server.", email);
        } else {
            logger.info("Ko-fi membership: server {} on plan {} until {} ({}).", serverId, plan, paidUntil, outcome);
        }
    }

    /**
     * Admin: records by hand a membership payment Ko-fi never delivered (the API was down longer than Ko-fi
     * retries). Same effect as the webhook: the membership of {@code email} is extended and linked to
     * {@code server}. Recorded under the Ko-fi transaction id, so the real webhook, if it ever arrives, is ignored.
     *
     * @return false if a payment with this transaction id is already recorded.
     */
    public boolean grant(String transactionId, String email, ServerRecord server, String plan) throws SQLException {
        if (subscriptions.paymentExists(transactionId)) {
            return false;
        }
        Instant now = Instant.now();
        Optional<SubscriptionRepository.Subscription> existing = subscriptions.findByEmail(email);
        Instant start = existing.map(SubscriptionRepository.Subscription::paidUntil).filter(now::isBefore).orElse(now);
        Instant paidUntil = start.plus(Duration.ofDays(config.get().kofi().daysPerPayment()));
        SubscriptionRepository.Payment payment = new SubscriptionRepository.Payment(transactionId, now, email, "", "",
                "Subscription", null, true, null, server.id(), "granted by admin");
        subscriptions.applyMembershipPayment(payment, plan, paidUntil, server.id());
        logger.info("Admin granted a Ko-fi payment ({}) of {}: server {} on plan {} until {}.",
                transactionId, email, server.id(), plan, paidUntil);
        return true;
    }

    private Optional<ServerRecord> findCode(String message) throws SQLException {
        Matcher matcher = CODE.matcher(message);
        while (matcher.find()) {
            Optional<ServerRecord> server = servers.findByLinkCode(matcher.group().toUpperCase(Locale.ROOT));
            if (server.isPresent()) {
                return server;
            }
        }
        return Optional.empty();
    }

    private static SubscriptionRepository.Payment withOutcome(SubscriptionRepository.Payment payment, Long serverId, String outcome) {
        return new SubscriptionRepository.Payment(payment.transactionId(), payment.receivedAt(), payment.email(),
                payment.amount(), payment.currency(), payment.type(), payment.tier(), payment.subscription(),
                payment.message(), serverId, outcome);
    }

    /** Ko-fi posts {@code data=<url-encoded JSON>}; a raw JSON body is accepted too (tests). */
    private static JsonObject parse(String body) throws ApiException {
        String json = body.strip();
        if (!json.startsWith("{")) {
            json = null;
            for (String field : body.split("&")) {
                if (field.startsWith("data=")) {
                    json = URLDecoder.decode(field.substring(5), StandardCharsets.UTF_8);
                }
            }
        }
        if (json == null) {
            throw new ApiException(400, "INVALID_REQUEST", "No data field.");
        }
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                throw new ApiException(400, "INVALID_REQUEST", "Invalid data.");
            }
            return element.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new ApiException(400, "INVALID_REQUEST", "Invalid data.");
        }
    }

    private static String text(JsonObject json, String name) {
        JsonElement element = json.get(name);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static boolean bool(JsonObject json, String name) {
        JsonElement element = json.get(name);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean() && element.getAsBoolean();
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
