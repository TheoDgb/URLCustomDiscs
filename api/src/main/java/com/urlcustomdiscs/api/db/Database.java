package com.urlcustomdiscs.api.db;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * The SQLite database (data.db). One connection shared by everyone, used under a lock: the API makes
 * a few small queries per job, far below what SQLite handles.
 *
 * <p>The schema evolves with numbered migrations: never edit one that was released, add the next one.
 */
public final class Database implements AutoCloseable {

    private static final List<String> MIGRATIONS = List.of(
            // 1: servers and their packs
            """
            CREATE TABLE servers (
                id              INTEGER PRIMARY KEY AUTOINCREMENT,
                token_hash      TEXT    NOT NULL UNIQUE,
                public_id       TEXT    NOT NULL UNIQUE,
                plan            TEXT    NOT NULL,
                created_at      INTEGER NOT NULL,
                last_used_at    INTEGER NOT NULL,
                java_key        TEXT,
                java_sha1       TEXT,
                java_size       INTEGER NOT NULL DEFAULT 0,
                bedrock_key     TEXT,
                bedrock_size    INTEGER NOT NULL DEFAULT 0,
                bedrock_hash    TEXT    NOT NULL DEFAULT '',
                bedrock_version INTEGER NOT NULL DEFAULT 0
            );
            CREATE INDEX servers_last_used ON servers (last_used_at);
            """,
            // 2: Ko-fi memberships
            """
            ALTER TABLE servers ADD COLUMN link_code TEXT;
            ALTER TABLE servers ADD COLUMN disc_count INTEGER NOT NULL DEFAULT 0;
            CREATE UNIQUE INDEX servers_link_code ON servers (link_code);
            CREATE TABLE subscriptions (
                id         INTEGER PRIMARY KEY AUTOINCREMENT,
                email      TEXT    NOT NULL UNIQUE,
                server_id  INTEGER UNIQUE REFERENCES servers (id) ON DELETE SET NULL,
                plan       TEXT    NOT NULL,
                paid_until INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE payments (
                transaction_id TEXT    PRIMARY KEY,
                received_at    INTEGER NOT NULL,
                email          TEXT    NOT NULL,
                amount         TEXT    NOT NULL,
                currency       TEXT    NOT NULL,
                type           TEXT    NOT NULL,
                tier           TEXT,
                subscription   INTEGER NOT NULL,
                message        TEXT,
                server_id      INTEGER,
                outcome        TEXT    NOT NULL
            );
            CREATE INDEX payments_received ON payments (received_at);
            """,
            // 3: several memberships may cover one server (a gift never detaches the owner's membership).
            // SQLite cannot drop a UNIQUE constraint: the table is rebuilt.
            """
            CREATE TABLE subscriptions_new (
                id         INTEGER PRIMARY KEY AUTOINCREMENT,
                email      TEXT    NOT NULL UNIQUE,
                server_id  INTEGER REFERENCES servers (id) ON DELETE SET NULL,
                plan       TEXT    NOT NULL,
                paid_until INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            );
            INSERT INTO subscriptions_new SELECT id, email, server_id, plan, paid_until, created_at FROM subscriptions;
            DROP TABLE subscriptions;
            ALTER TABLE subscriptions_new RENAME TO subscriptions;
            CREATE INDEX subscriptions_server ON subscriptions (server_id);
            """,
            // 4: Premium days given by the admin. They extend the server's Ko-fi membership, or a "gift:"
            // subscription of the server when it has none running (subscription_id: where the days went).
            """
            CREATE TABLE gifts (
                id              INTEGER PRIMARY KEY AUTOINCREMENT,
                server_id       INTEGER NOT NULL,
                subscription_id INTEGER NOT NULL,
                days            INTEGER NOT NULL,
                plan            TEXT    NOT NULL,
                note            TEXT,
                created_at      INTEGER NOT NULL,
                cancelled_at    INTEGER
            );
            CREATE INDEX gifts_created ON gifts (created_at);
            """);

    private final Connection connection;

    public Database(Path file) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            // WAL: a crash never leaves a half-written database.
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        }
        migrate();
    }

    /** Runs {@code work} with the connection, alone. */
    public synchronized <T> T with(SqlWork<T> work) throws SQLException {
        return work.run(connection);
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private void migrate() throws SQLException {
        int current;
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            current = result.next() ? result.getInt(1) : 0;
        }
        for (int version = current + 1; version <= MIGRATIONS.size(); version++) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                for (String sql : MIGRATIONS.get(version - 1).split(";")) {
                    if (!sql.isBlank()) {
                        statement.execute(sql);
                    }
                }
                statement.execute("PRAGMA user_version = " + version);
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw new SQLException("Database migration " + version + " failed: " + e.getMessage(), e);
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
