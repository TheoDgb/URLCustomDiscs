package com.urlcustomdiscs.api.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** The servers table. Tokens are never stored, only their SHA-256. */
public final class ServerRepository {

    /** Every server column, plus its longest-running membership if it has one. */
    private static final String SELECT = "SELECT servers.id, servers.public_id, servers.plan, servers.created_at, "
            + "servers.last_used_at, servers.java_key, servers.java_sha1, servers.java_size, servers.bedrock_key, "
            + "servers.bedrock_size, servers.bedrock_hash, servers.bedrock_version, servers.link_code, servers.disc_count, "
            + "best.plan AS subscription_plan, best.paid_until AS subscription_until "
            + "FROM servers LEFT JOIN ("
            // Of the memberships covering a server, the one that runs the longest. (SQLite: with MAX(),
            // the other columns come from the row that has the maximum.)
            + "SELECT server_id, plan, MAX(paid_until) AS paid_until FROM subscriptions WHERE server_id IS NOT NULL GROUP BY server_id"
            + ") AS best ON best.server_id = servers.id ";

    private final Database database;

    public ServerRepository(Database database) {
        this.database = database;
    }

    public ServerRecord create(String tokenHash, String publicId, String plan, Instant now) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO servers (token_hash, public_id, plan, created_at, last_used_at) VALUES (?, ?, ?, ?, ?)")) {
                statement.setString(1, tokenHash);
                statement.setString(2, publicId);
                statement.setString(3, plan);
                statement.setLong(4, now.getEpochSecond());
                statement.setLong(5, now.getEpochSecond());
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE servers.token_hash = ?")) {
                statement.setString(1, tokenHash);
                return single(statement).orElseThrow();
            }
        });
    }

    public Optional<ServerRecord> findByTokenHash(String tokenHash) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE servers.token_hash = ?")) {
                statement.setString(1, tokenHash);
                return single(statement);
            }
        });
    }

    public Optional<ServerRecord> findById(long id) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE servers.id = ?")) {
                statement.setLong(1, id);
                return single(statement);
            }
        });
    }

    public void touch(long id, Instant now) throws SQLException {
        database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("UPDATE servers SET last_used_at = ? WHERE id = ?")) {
                statement.setLong(1, now.getEpochSecond());
                statement.setLong(2, id);
                return statement.executeUpdate();
            }
        });
    }

    /** Saves the packs of a finished job. */
    public void updatePacks(long id, ServerRecord.StoredPack javaPack, ServerRecord.StoredPack bedrockPack,
                            String bedrockHash, int bedrockVersion, int discCount) throws SQLException {
        database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE servers SET java_key = ?, java_sha1 = ?, java_size = ?,
                        bedrock_key = ?, bedrock_size = ?, bedrock_hash = ?, bedrock_version = ?, disc_count = ?
                    WHERE id = ?""")) {
                setPack(statement, 1, javaPack);
                statement.setLong(3, javaPack == null ? 0 : javaPack.size());
                statement.setString(4, bedrockPack == null ? null : bedrockPack.key());
                statement.setLong(5, bedrockPack == null ? 0 : bedrockPack.size());
                statement.setString(6, bedrockHash);
                statement.setInt(7, bedrockVersion);
                statement.setInt(8, discCount);
                statement.setLong(9, id);
                return statement.executeUpdate();
            }
        });
    }

    /** The server's own plan, used when no membership is active ("free", or another one given by the admin). */
    public void setPlan(long id, String plan) throws SQLException {
        database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("UPDATE servers SET plan = ? WHERE id = ?")) {
                statement.setString(1, plan);
                statement.setLong(2, id);
                return statement.executeUpdate();
            }
        });
    }

    public Optional<ServerRecord> findByLinkCode(String linkCode) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE servers.link_code = ?")) {
                statement.setString(1, linkCode);
                return single(statement);
            }
        });
    }

    /** The server's link code, created the first time. {@code generator} makes candidates until one is unused. */
    public String linkCode(long id, Supplier<String> generator) throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT link_code FROM servers WHERE id = ?")) {
                statement.setLong(1, id);
                try (ResultSet result = statement.executeQuery()) {
                    if (result.next() && result.getString(1) != null) {
                        return result.getString(1);
                    }
                }
            }
            for (int attempt = 0; ; attempt++) {
                String code = generator.get();
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE servers SET link_code = ? WHERE id = ? AND link_code IS NULL")) {
                    statement.setString(1, code);
                    statement.setLong(2, id);
                    statement.executeUpdate();
                    return code;
                } catch (SQLException e) {
                    if (attempt >= 10) {
                        throw e; // the index refused 10 random codes: something else is wrong
                    }
                }
            }
        });
    }

    public void delete(long id) throws SQLException {
        database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM servers WHERE id = ?")) {
                statement.setLong(1, id);
                return statement.executeUpdate();
            }
        });
    }

    /** Total size of every stored pack, for the storage quota. */
    public long totalStoredBytes() throws SQLException {
        return database.with(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT COALESCE(SUM(java_size + bedrock_size), 0) FROM servers");
                 ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getLong(1) : 0L;
            }
        });
    }

    public List<ServerRecord> inactiveSince(Instant limit) throws SQLException {
        return database.with(connection -> {
            // Inactive since the later of its last use and the end of its Premium (paid or given): a server
            // with Premium running is never deleted, and gets the full delay once its Premium ends.
            try (PreparedStatement statement = connection.prepareStatement(
                    SELECT + "WHERE MAX(servers.last_used_at, COALESCE(best.paid_until, 0)) < ?")) {
                statement.setLong(1, limit.getEpochSecond());
                List<ServerRecord> servers = new ArrayList<>();
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        servers.add(read(result));
                    }
                }
                return servers;
            }
        });
    }

    private static void setPack(PreparedStatement statement, int index, ServerRecord.StoredPack pack) throws SQLException {
        if (pack == null) {
            statement.setNull(index, Types.VARCHAR);
            statement.setNull(index + 1, Types.VARCHAR);
        } else {
            statement.setString(index, pack.key());
            statement.setString(index + 1, pack.fingerprint());
        }
    }

    private static Optional<ServerRecord> single(PreparedStatement statement) throws SQLException {
        try (ResultSet result = statement.executeQuery()) {
            return result.next() ? Optional.of(read(result)) : Optional.empty();
        }
    }

    private static ServerRecord read(ResultSet result) throws SQLException {
        String javaKey = result.getString("java_key");
        String bedrockKey = result.getString("bedrock_key");
        int bedrockVersion = result.getInt("bedrock_version");
        String subscriptionPlan = result.getString("subscription_plan");
        ServerRecord.Subscription subscription = subscriptionPlan == null ? null
                : new ServerRecord.Subscription(subscriptionPlan, Instant.ofEpochSecond(result.getLong("subscription_until")));
        return new ServerRecord(
                result.getLong("id"),
                result.getString("public_id"),
                result.getString("plan"),
                Instant.ofEpochSecond(result.getLong("created_at")),
                Instant.ofEpochSecond(result.getLong("last_used_at")),
                javaKey == null ? null : new ServerRecord.StoredPack(javaKey, result.getString("java_sha1"), result.getLong("java_size")),
                bedrockKey == null ? null : new ServerRecord.StoredPack(bedrockKey, String.valueOf(bedrockVersion), result.getLong("bedrock_size")),
                result.getString("bedrock_hash"),
                bedrockVersion,
                result.getString("link_code"),
                result.getInt("disc_count"),
                subscription);
    }
}
