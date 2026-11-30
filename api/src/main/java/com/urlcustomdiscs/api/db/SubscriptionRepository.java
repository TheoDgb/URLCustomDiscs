package com.urlcustomdiscs.api.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Ko-fi memberships and the payments received. A membership (one Ko-fi e-mail) covers one server; a server
 * can be covered by several memberships, the one running the longest counts.
 *
 * <p>Gifts (Premium given by the admin) are added to the server's running Ko-fi membership, or else to a
 * subscription of the server whose e-mail starts with {@value #GIFT_PREFIX} (a "gift holder": no "@", so it can
 * never be claimed, and always linked to a server). When a Ko-fi membership is linked to, paid for or moved to
 * a server with a running gift holder, the rest of the gift moves to the end of the membership: paid days
 * always come after the gift, none are lost.
 */
public final class SubscriptionRepository {

    /** A payment as Ko-fi sent it, plus what the API did with it. */
    public record Payment(String transactionId, Instant receivedAt, String email, String amount, String currency,
                          String type, String tier, boolean subscription, String message, Long serverId, String outcome) {
    }

    /** @param serverId null while the membership is not linked to a server. */
    public record Subscription(long id, String email, Long serverId, String plan, Instant paidUntil) {
    }

    /** E-mail prefix of the subscriptions that only hold gifts. */
    public static final String GIFT_PREFIX = "gift:";

    /** A gift, as listed by the admin. {@code heldBy}: the Ko-fi e-mail whose membership holds it, or null. */
    public record Gift(long id, long serverId, int days, String plan, String note, Instant createdAt,
                       Instant cancelledAt, String heldBy) {
    }

    private final Database database;

    public SubscriptionRepository(Database database) {
        this.database = database;
    }

    public boolean paymentExists(String transactionId) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM payments WHERE transaction_id = ?")) {
                statement.setString(1, transactionId);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next();
                }
            }
        });
    }

    public Optional<Subscription> findByEmail(String email) throws SQLException {
        return database.with(connection -> findByEmail(connection, email));
    }

    /**
     * Records a membership payment: extends the membership of {@code email} to {@code paidUntil}, links it to
     * {@code serverId} when given (moving it from its previous server), and saves the payment. Other
     * memberships of that server are left alone. All or nothing.
     */
    public void applyMembershipPayment(Payment payment, String plan, Instant paidUntil, Long serverId) throws SQLException {
        database.with(connection -> inTransaction(connection, () -> {
            Optional<Subscription> existing = findByEmail(connection, payment.email());
            Long linkedServer = serverId != null ? serverId : existing.map(Subscription::serverId).orElse(null);
            if (existing.isPresent()) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE subscriptions SET plan = ?, paid_until = ?, server_id = COALESCE(?, server_id) WHERE id = ?")) {
                    statement.setString(1, plan);
                    statement.setLong(2, paidUntil.getEpochSecond());
                    setNullableLong(statement, 3, serverId);
                    statement.setLong(4, existing.get().id());
                    statement.executeUpdate();
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO subscriptions (email, server_id, plan, paid_until, created_at) VALUES (?, ?, ?, ?, ?)")) {
                    statement.setString(1, payment.email());
                    setNullableLong(statement, 2, serverId);
                    statement.setString(3, plan);
                    statement.setLong(4, paidUntil.getEpochSecond());
                    statement.setLong(5, payment.receivedAt().getEpochSecond());
                    statement.executeUpdate();
                }
            }
            if (linkedServer != null) {
                absorbGifts(connection, payment.email(), linkedServer, payment.receivedAt());
            }
            insertPayment(connection, payment);
        }));
    }

    /** Records a payment that changes no membership (donation, shop order...). */
    public void recordPayment(Payment payment) throws SQLException {
        database.with(connection -> {
            insertPayment(connection, payment);
            return null;
        });
    }

    /** Admin: links the membership of {@code email} to a server. Returns false if there is no such membership. */
    public boolean link(String email, long serverId) throws SQLException {
        return database.with(connection -> inTransaction(connection, () -> {
            if (findByEmail(connection, email).isEmpty()) {
                return false;
            }
            try (PreparedStatement statement = connection.prepareStatement("UPDATE subscriptions SET server_id = ? WHERE email = ?")) {
                statement.setLong(1, serverId);
                statement.setString(2, email);
                statement.executeUpdate();
            }
            absorbGifts(connection, email, serverId, Instant.now());
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE payments SET server_id = ?, outcome = 'linked by admin' WHERE email = ? AND server_id IS NULL "
                            + "AND outcome = 'not linked yet'")) {
                statement.setLong(1, serverId);
                statement.setString(2, email);
                statement.executeUpdate();
            }
            return true;
        }));
    }

    /**
     * Moves every membership covering {@code fromServer} to {@code toServer} (a server replaced by a new one).
     * Returns how many were moved.
     */
    public int move(long fromServer, long toServer) throws SQLException {
        return database.with(connection -> inTransaction(connection, () -> {
            int moved;
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE subscriptions SET server_id = ? WHERE server_id = ?")) {
                statement.setLong(1, toServer);
                statement.setLong(2, fromServer);
                moved = statement.executeUpdate();
            }
            // A gift the new server already had goes to the end of the membership that arrived.
            Instant now = Instant.now();
            Optional<Subscription> membership = runningMembership(connection, toServer, now);
            if (membership.isPresent()) {
                absorbGifts(connection, membership.get().email(), toServer, now);
            }
            return moved;
        }));
    }

    /** What {@link #claim} did. */
    public enum ClaimResult { CLAIMED, ALREADY_THIS_SERVER, NOTHING_TO_CLAIM, TOO_OLD }

    /**
     * {@code /customdisc premium link <e-mail>}: links the membership of {@code email} to {@code serverId}, but
     * only if it is linked to no server yet, still running, and paid within {@code maxAge}. A membership already
     * on a server only moves with /customdisc premium move (run from that server) or by the admin.
     */
    public ClaimResult claim(String email, long serverId, Instant now, Duration maxAge) throws SQLException {
        return database.with(connection -> inTransaction(connection, () -> {
            Optional<Subscription> subscription = findByEmail(connection, email);
            if (subscription.isEmpty() || !subscription.get().paidUntil().isAfter(now)) {
                return ClaimResult.NOTHING_TO_CLAIM;
            }
            if (subscription.get().serverId() != null) {
                return subscription.get().serverId() == serverId ? ClaimResult.ALREADY_THIS_SERVER : ClaimResult.NOTHING_TO_CLAIM;
            }
            long lastPayment;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT COALESCE(MAX(received_at), 0) FROM payments
                    WHERE email = ? AND subscription = 1 AND outcome NOT LIKE 'no plan%' AND outcome NOT LIKE 'refunded%'""")) {
                statement.setString(1, email);
                try (ResultSet result = statement.executeQuery()) {
                    lastPayment = result.next() ? result.getLong(1) : 0;
                }
            }
            if (Instant.ofEpochSecond(lastPayment).isBefore(now.minus(maxAge))) {
                return ClaimResult.TOO_OLD;
            }
            try (PreparedStatement statement = connection.prepareStatement("UPDATE subscriptions SET server_id = ? WHERE email = ?")) {
                statement.setLong(1, serverId);
                statement.setString(2, email);
                statement.executeUpdate();
            }
            absorbGifts(connection, email, serverId, now);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE payments SET server_id = ?, outcome = 'linked with /customdisc premium link' "
                            + "WHERE email = ? AND server_id IS NULL AND outcome = 'not linked yet'")) {
                statement.setLong(1, serverId);
                statement.setString(2, email);
                statement.executeUpdate();
            }
            return ClaimResult.CLAIMED;
        }));
    }

    /** What {@link #refund} did. */
    public enum RefundResult { REFUNDED, REFUNDED_NO_PLAN, ALREADY_REFUNDED, NOT_FOUND }

    /**
     * A payment refunded on Ko-fi (Ko-fi sends no webhook for that): marks it refunded and takes back the
     * {@code days} it added to its membership. Other payments are untouched; refunding twice changes nothing.
     */
    public RefundResult refund(String transactionId, int days) throws SQLException {
        return database.with(connection -> inTransaction(connection, () -> {
            String email;
            String outcome;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT email, outcome FROM payments WHERE transaction_id = ?")) {
                statement.setString(1, transactionId);
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return RefundResult.NOT_FOUND;
                    }
                    email = result.getString("email");
                    outcome = result.getString("outcome");
                }
            }
            if (outcome.startsWith("refunded")) {
                return RefundResult.ALREADY_REFUNDED;
            }
            // Payments recorded with "no plan (...)" never extended a membership.
            boolean gaveDays = !outcome.startsWith("no plan");
            if (gaveDays) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE subscriptions SET paid_until = paid_until - ? WHERE email = ?")) {
                    statement.setLong(1, days * 86_400L);
                    statement.setString(2, email);
                    statement.executeUpdate();
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE payments SET outcome = ? WHERE transaction_id = ?")) {
                statement.setString(1, "refunded (was: " + outcome + ")");
                statement.setString(2, transactionId);
                statement.executeUpdate();
            }
            return gaveDays ? RefundResult.REFUNDED : RefundResult.REFUNDED_NO_PLAN;
        }));
    }

    /**
     * Gives {@code days} of {@code plan} to a server: added to the end of its running Ko-fi membership, or
     * else to its gift holder (after its end if it still runs, from now otherwise). Returns the new end.
     */
    public Instant gift(long serverId, int days, String plan, String note, Instant now) throws SQLException {
        return database.with(connection -> inTransaction(connection, () -> {
            long seconds = days * 86_400L;
            Optional<Subscription> membership = runningMembership(connection, serverId, now);
            long targetId;
            Instant until;
            if (membership.isPresent()) {
                targetId = membership.get().id();
                until = membership.get().paidUntil().plusSeconds(seconds);
                setPaidUntil(connection, targetId, until);
            } else {
                Optional<Subscription> holder = giftHolder(connection, serverId);
                if (holder.isPresent()) {
                    targetId = holder.get().id();
                    Instant start = holder.get().paidUntil().isAfter(now) ? holder.get().paidUntil() : now;
                    until = start.plusSeconds(seconds);
                    try (PreparedStatement statement = connection.prepareStatement(
                            "UPDATE subscriptions SET plan = ?, paid_until = ? WHERE id = ?")) {
                        statement.setString(1, plan);
                        statement.setLong(2, until.getEpochSecond());
                        statement.setLong(3, targetId);
                        statement.executeUpdate();
                    }
                } else {
                    until = now.plusSeconds(seconds);
                    try (PreparedStatement statement = connection.prepareStatement(
                            "INSERT INTO subscriptions (email, server_id, plan, paid_until, created_at) VALUES (?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        statement.setString(1, GIFT_PREFIX + UUID.randomUUID());
                        statement.setLong(2, serverId);
                        statement.setString(3, plan);
                        statement.setLong(4, until.getEpochSecond());
                        statement.setLong(5, now.getEpochSecond());
                        statement.executeUpdate();
                        try (ResultSet keys = statement.getGeneratedKeys()) {
                            keys.next();
                            targetId = keys.getLong(1);
                        }
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO gifts (server_id, subscription_id, days, plan, note, created_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                statement.setLong(1, serverId);
                statement.setLong(2, targetId);
                statement.setInt(3, days);
                statement.setString(4, plan);
                statement.setString(5, note);
                statement.setLong(6, now.getEpochSecond());
                statement.executeUpdate();
            }
            return until;
        }));
    }

    /** What {@link #cancelGift} did. */
    public enum CancelResult { CANCELLED, ALREADY_CANCELLED, NOT_FOUND }

    /**
     * Takes back the days of a gift (a mistake), from the subscription that holds them now. Never ends
     * that subscription in the past: days of the gift already used stay used.
     */
    public CancelResult cancelGift(long giftId, Instant now) throws SQLException {
        return database.with(connection -> inTransaction(connection, () -> {
            long subscriptionId;
            int days;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT subscription_id, days, cancelled_at FROM gifts WHERE id = ?")) {
                statement.setLong(1, giftId);
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return CancelResult.NOT_FOUND;
                    }
                    result.getLong("cancelled_at");
                    if (!result.wasNull()) {
                        return CancelResult.ALREADY_CANCELLED;
                    }
                    subscriptionId = result.getLong("subscription_id");
                    days = result.getInt("days");
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE subscriptions SET paid_until = MAX(paid_until - ?, ?) WHERE id = ?")) {
                statement.setLong(1, days * 86_400L);
                statement.setLong(2, now.getEpochSecond());
                statement.setLong(3, subscriptionId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("UPDATE gifts SET cancelled_at = ? WHERE id = ?")) {
                statement.setLong(1, now.getEpochSecond());
                statement.setLong(2, giftId);
                statement.executeUpdate();
            }
            return CancelResult.CANCELLED;
        }));
    }

    public List<Gift> recentGifts(int limit) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT gifts.*, subscriptions.email AS held_by FROM gifts
                    LEFT JOIN subscriptions ON subscriptions.id = gifts.subscription_id
                    ORDER BY gifts.created_at DESC, gifts.id DESC LIMIT ?""")) {
                statement.setInt(1, limit);
                List<Gift> gifts = new ArrayList<>();
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        long cancelled = result.getLong("cancelled_at");
                        Instant cancelledAt = result.wasNull() ? null : Instant.ofEpochSecond(cancelled);
                        String heldBy = result.getString("held_by");
                        gifts.add(new Gift(result.getLong("id"), result.getLong("server_id"), result.getInt("days"),
                                result.getString("plan"), result.getString("note"),
                                Instant.ofEpochSecond(result.getLong("created_at")), cancelledAt,
                                heldBy == null || heldBy.startsWith(GIFT_PREFIX) ? null : heldBy));
                    }
                }
                return gifts;
            }
        });
    }

    public List<Payment> recentPayments(int limit) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM payments ORDER BY received_at DESC LIMIT ?")) {
                statement.setInt(1, limit);
                List<Payment> payments = new ArrayList<>();
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        long serverId = result.getLong("server_id");
                        payments.add(new Payment(result.getString("transaction_id"),
                                Instant.ofEpochSecond(result.getLong("received_at")), result.getString("email"),
                                result.getString("amount"), result.getString("currency"), result.getString("type"),
                                result.getString("tier"), result.getInt("subscription") != 0, result.getString("message"),
                                result.wasNull() ? null : serverId, result.getString("outcome")));
                    }
                }
                return payments;
            }
        });
    }

    // ---- helpers (connection already locked by Database.with) ----

    /** The server's Ko-fi membership (not a gift holder) that runs the longest, if one still runs. */
    private static Optional<Subscription> runningMembership(Connection connection, long serverId, Instant now) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT email FROM subscriptions WHERE server_id = ? AND email NOT LIKE '" + GIFT_PREFIX + "%' "
                        + "AND paid_until > ? ORDER BY paid_until DESC LIMIT 1")) {
            statement.setLong(1, serverId);
            statement.setLong(2, now.getEpochSecond());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? findByEmail(connection, result.getString(1)) : Optional.empty();
            }
        }
    }

    /** The server's gift holder that ends the latest, running or not. */
    private static Optional<Subscription> giftHolder(Connection connection, long serverId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT email FROM subscriptions WHERE server_id = ? AND email LIKE '" + GIFT_PREFIX + "%' "
                        + "ORDER BY paid_until DESC LIMIT 1")) {
            statement.setLong(1, serverId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? findByEmail(connection, result.getString(1)) : Optional.empty();
            }
        }
    }

    /**
     * Moves what is left of the server's running gift holders to the end of the membership of {@code email}
     * (just linked to, paid for or moved to this server), so its paid days come after the gift.
     */
    private static void absorbGifts(Connection connection, String email, long serverId, Instant now) throws SQLException {
        if (email.startsWith(GIFT_PREFIX)) {
            return;
        }
        Optional<Subscription> membership = findByEmail(connection, email);
        if (membership.isEmpty()) {
            return;
        }
        long left = 0;
        List<Long> holders = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, paid_until FROM subscriptions WHERE server_id = ? AND email LIKE '" + GIFT_PREFIX + "%' "
                        + "AND paid_until > ?")) {
            statement.setLong(1, serverId);
            statement.setLong(2, now.getEpochSecond());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    holders.add(result.getLong("id"));
                    left += result.getLong("paid_until") - now.getEpochSecond();
                }
            }
        }
        if (holders.isEmpty()) {
            return;
        }
        Instant base = membership.get().paidUntil().isAfter(now) ? membership.get().paidUntil() : now;
        setPaidUntil(connection, membership.get().id(), base.plusSeconds(left));
        for (long holder : holders) {
            setPaidUntil(connection, holder, now);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE gifts SET subscription_id = ? WHERE subscription_id = ?")) {
                statement.setLong(1, membership.get().id());
                statement.setLong(2, holder);
                statement.executeUpdate();
            }
        }
    }

    private static void setPaidUntil(Connection connection, long subscriptionId, Instant until) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("UPDATE subscriptions SET paid_until = ? WHERE id = ?")) {
            statement.setLong(1, until.getEpochSecond());
            statement.setLong(2, subscriptionId);
            statement.executeUpdate();
        }
    }

    private static Optional<Subscription> findByEmail(Connection connection, String email) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, email, server_id, plan, paid_until FROM subscriptions WHERE email = ?")) {
            statement.setString(1, email);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                long serverId = result.getLong("server_id");
                Long server = result.wasNull() ? null : serverId;
                return Optional.of(new Subscription(result.getLong("id"), result.getString("email"), server,
                        result.getString("plan"), Instant.ofEpochSecond(result.getLong("paid_until"))));
            }
        }
    }

    private static void insertPayment(Connection connection, Payment payment) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO payments (transaction_id, received_at, email, amount, currency, type, tier, subscription,
                    message, server_id, outcome) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            statement.setString(1, payment.transactionId());
            statement.setLong(2, payment.receivedAt().getEpochSecond());
            statement.setString(3, payment.email());
            statement.setString(4, payment.amount());
            statement.setString(5, payment.currency());
            statement.setString(6, payment.type());
            statement.setString(7, payment.tier());
            statement.setInt(8, payment.subscription() ? 1 : 0);
            statement.setString(9, payment.message());
            setNullableLong(statement, 10, payment.serverId());
            statement.setString(11, payment.outcome());
            statement.executeUpdate();
        }
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setLong(index, value);
        }
    }

    @FunctionalInterface
    private interface TransactionWork<T> {
        T run() throws SQLException;
    }

    @FunctionalInterface
    private interface VoidTransactionWork {
        void run() throws SQLException;
    }

    private static <T> T inTransaction(Connection connection, TransactionWork<T> work) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = work.run();
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static Void inTransaction(Connection connection, VoidTransactionWork work) throws SQLException {
        return inTransaction(connection, () -> {
            work.run();
            return null;
        });
    }
}
