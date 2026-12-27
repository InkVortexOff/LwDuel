package ru.decryptovsky.lwduel.database;

import ru.decryptovsky.lwduel.LwDuel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class DatabaseManager {

    private static final String CREATE_TABLE = """
            CREATE TABLE IF NOT EXISTS player_stats (
                uuid TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                wins INTEGER NOT NULL DEFAULT 0,
                losses INTEGER NOT NULL DEFAULT 0,
                elo INTEGER NOT NULL DEFAULT 1000
            )
            """;

    private static final String CREATE_NAME_INDEX = """
            CREATE INDEX IF NOT EXISTS idx_player_stats_name
            ON player_stats(name COLLATE NOCASE)
            """;

    private static final String CREATE_BANS = """
            CREATE TABLE IF NOT EXISTS duel_bans (
                uuid TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                expires_at INTEGER NOT NULL
            )
            """;

    private static final String UPSERT_BAN = """
            INSERT INTO duel_bans(uuid, name, expires_at)
            VALUES(?, ?, ?)
            ON CONFLICT(uuid) DO UPDATE SET
                name = excluded.name,
                expires_at = excluded.expires_at
            """;

    private static final String ENSURE_PLAYER = """
            INSERT INTO player_stats(uuid, name, wins, losses, elo)
            VALUES(?, ?, 0, 0, ?)
            ON CONFLICT(uuid) DO NOTHING
            """;

    private static final String SELECT_ELO = "SELECT elo FROM player_stats WHERE uuid = ?";

    private static final String UPDATE_RESULT = """
            UPDATE player_stats
            SET name = ?, wins = wins + ?, losses = losses + ?, elo = ?
            WHERE uuid = ?
            """;

    private final LwDuel plugin;
    private final Path databaseFile;
    private final Map<UUID, DuelBan> duelBans = new ConcurrentHashMap<>();
    private Connection connection;
    private ExecutorService executor;
    private int startingElo = 1000;

    public DatabaseManager(LwDuel plugin) {
        this.plugin = plugin;
        this.databaseFile = plugin.getDataFolder().toPath().resolve("stats.db");
    }

    public void initialize(int startingElo) throws IOException, SQLException, ClassNotFoundException {
        Files.createDirectories(databaseFile.getParent());
        Class.forName("org.sqlite.JDBC");

        this.startingElo = Math.max(0, startingElo);
        connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA busy_timeout=5000");
            statement.executeUpdate(CREATE_TABLE);
            statement.executeUpdate(CREATE_NAME_INDEX);
            statement.executeUpdate(CREATE_BANS);

            if (!hasColumn(statement, "player_stats", "elo")) {
                statement.executeUpdate("ALTER TABLE player_stats ADD COLUMN elo INTEGER NOT NULL DEFAULT " + this.startingElo);
            }
        }

        loadDuelBans();
        executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "LwDuel-SQLite");
            thread.setDaemon(true);
            return thread;
        });
    }

    public CompletableFuture<PlayerStats> getStats(UUID uuid, String fallbackName) {
        return submit(() -> loadByUuid(uuid, fallbackName));
    }

    public CompletableFuture<PlayerStats> getStatsByName(String name) {
        return submit(() -> loadByName(name));
    }

    public CompletableFuture<EloResult> recordDuelResult(
            UUID winnerId,
            String winnerName,
            UUID loserId,
            String loserName,
            int kFactor,
            int minimumElo
    ) {
        return submitResult(() -> applyResult(winnerId, winnerName, loserId, loserName, kFactor, minimumElo));
    }

    public boolean isDuelBanned(UUID uuid) {
        DuelBan ban = getDuelBan(uuid);
        return ban != null;
    }

    public DuelBan getDuelBan(UUID uuid) {
        DuelBan ban = duelBans.get(uuid);

        if (ban == null) {
            return null;
        }

        if (ban.expired(System.currentTimeMillis())) {
            duelBans.remove(uuid, ban);
            deleteDuelBan(uuid);
            return null;
        }

        return ban;
    }

    public int getActiveDuelBans() {
        long now = System.currentTimeMillis();
        duelBans.values().removeIf(ban -> ban.expired(now));
        return duelBans.size();
    }

    public void banDuelPlayer(UUID uuid, String name, long expiresAt) {
        duelBans.put(uuid, new DuelBan(uuid, name, expiresAt));
        executeUpdate(UPSERT_BAN, uuid.toString(), name, Long.toString(expiresAt));
    }

    public CompletableFuture<Boolean> unbanDuelPlayer(UUID uuid) {
        DuelBan removed = duelBans.remove(uuid);
        CompletableFuture<Boolean> future = new CompletableFuture<>();

        if (removed == null) {
            future.complete(false);
            return future;
        }

        if (executor == null || executor.isShutdown()) {
            future.completeExceptionally(new IllegalStateException("База данных уже закрыта"));
            return future;
        }

        executor.execute(() -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM duel_bans WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                future.complete(statement.executeUpdate() > 0);
            } catch (SQLException exception) {
                future.completeExceptionally(exception);
            }
        });

        return future;
    }

    public boolean isAvailable() {
        try {
            return connection != null && !connection.isClosed();
        } catch (SQLException exception) {
            return false;
        }
    }

    public void shutdown() {
        if (executor != null) {
            executor.shutdown();

            try {
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                executor.shutdownNow();
            }
        }

        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException exception) {
                plugin.getComponentLogger().error("Не удалось закрыть базу данных SQLite", exception);
            }
        }
    }

    private EloResult applyResult(
            UUID winnerId,
            String winnerName,
            UUID loserId,
            String loserName,
            int kFactor,
            int minimumElo
    ) throws SQLException {
        int safeKFactor = Math.max(1, kFactor);
        int safeMinimum = Math.max(0, minimumElo);
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try {
            ensurePlayer(winnerId, winnerName);
            ensurePlayer(loserId, loserName);

            int winnerElo = readElo(winnerId);
            int loserElo = readElo(loserId);
            double expectedWinner = 1.0 / (1.0 + Math.pow(10.0, (loserElo - winnerElo) / 400.0));
            int newWinnerElo = Math.max(safeMinimum,
                    (int) Math.round(winnerElo + safeKFactor * (1.0 - expectedWinner)));
            int newLoserElo = Math.max(safeMinimum,
                    (int) Math.round(loserElo - safeKFactor * expectedWinner));

            updatePlayer(winnerId, winnerName, 1, 0, newWinnerElo);
            updatePlayer(loserId, loserName, 0, 1, newLoserElo);
            connection.commit();

            return new EloResult(winnerElo, newWinnerElo, loserElo, newLoserElo);
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private void ensurePlayer(UUID uuid, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(ENSURE_PLAYER)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, name);
            statement.setInt(3, startingElo);
            statement.executeUpdate();
        }
    }

    private int readElo(UUID uuid) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_ELO)) {
            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt("elo") : startingElo;
            }
        }
    }

    private void updatePlayer(UUID uuid, String name, int winsDelta, int lossesDelta, int elo) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(UPDATE_RESULT)) {
            statement.setString(1, name);
            statement.setInt(2, winsDelta);
            statement.setInt(3, lossesDelta);
            statement.setInt(4, elo);
            statement.setString(5, uuid.toString());
            statement.executeUpdate();
        }
    }

    private void loadDuelBans() throws SQLException {
        long now = System.currentTimeMillis();

        try (PreparedStatement statement = connection.prepareStatement("SELECT uuid, name, expires_at FROM duel_bans")) {
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    UUID uuid = UUID.fromString(result.getString("uuid"));
                    String name = result.getString("name");
                    long expiresAt = result.getLong("expires_at");
                    DuelBan ban = new DuelBan(uuid, name, expiresAt);

                    if (!ban.expired(now)) {
                        duelBans.put(uuid, ban);
                    }
                }
            }
        }

        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM duel_bans WHERE expires_at != ? AND expires_at <= ?")) {
            statement.setLong(1, Long.MAX_VALUE);
            statement.setLong(2, now);
            statement.executeUpdate();
        }
    }

    private void deleteDuelBan(UUID uuid) {
        executeUpdate("DELETE FROM duel_bans WHERE uuid = ?", uuid.toString());
    }

    private void executeUpdate(String sql, String... parameters) {
        if (executor == null || executor.isShutdown()) {
            return;
        }

        executor.execute(() -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int index = 0; index < parameters.length; index++) {
                    statement.setString(index + 1, parameters[index]);
                }

                statement.executeUpdate();
            } catch (SQLException exception) {
                plugin.getComponentLogger().error("Не удалось обновить базу данных SQLite", exception);
            }
        });
    }

    private PlayerStats loadByUuid(UUID uuid, String fallbackName) throws SQLException {
        String sql = "SELECT name, wins, losses, elo FROM player_stats WHERE uuid = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return new PlayerStats(
                            result.getString("name"),
                            result.getInt("wins"),
                            result.getInt("losses"),
                            result.getInt("elo")
                    );
                }
            }
        }

        return new PlayerStats(fallbackName, 0, 0, startingElo);
    }

    private PlayerStats loadByName(String name) throws SQLException {
        String sql = """
                SELECT name, wins, losses, elo
                FROM player_stats
                WHERE name = ? COLLATE NOCASE
                ORDER BY wins + losses DESC
                LIMIT 1
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return new PlayerStats(
                            result.getString("name"),
                            result.getInt("wins"),
                            result.getInt("losses"),
                            result.getInt("elo")
                    );
                }
            }
        }

        return new PlayerStats(name, 0, 0, startingElo);
    }

    private boolean hasColumn(Statement statement, String table, String column) throws SQLException {
        try (ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }

        return false;
    }

    private CompletableFuture<PlayerStats> submit(SqlSupplier supplier) {
        CompletableFuture<PlayerStats> future = new CompletableFuture<>();

        if (executor == null || executor.isShutdown()) {
            future.completeExceptionally(new IllegalStateException("База данных уже закрыта"));
            return future;
        }

        executor.execute(() -> {
            try {
                future.complete(supplier.get());
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        });

        return future;
    }

    private CompletableFuture<EloResult> submitResult(SqlResultSupplier supplier) {
        CompletableFuture<EloResult> future = new CompletableFuture<>();

        if (executor == null || executor.isShutdown()) {
            future.completeExceptionally(new IllegalStateException("База данных уже закрыта"));
            return future;
        }

        executor.execute(() -> {
            try {
                future.complete(supplier.get());
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        });

        return future;
    }

    @FunctionalInterface
    private interface SqlSupplier {
        PlayerStats get() throws SQLException;
    }

    @FunctionalInterface
    private interface SqlResultSupplier {
        EloResult get() throws SQLException;
    }
}
