package vn.phuc.pscore.history;

import vn.phuc.pscore.database.DatabaseManager;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class HistoryService {

    private final DatabaseManager database;
    private final HistoryRepository repository;

    public HistoryService(
            DatabaseManager database,
            HistoryRepository repository
    ) {
        this.database = Objects.requireNonNull(
                database,
                "database"
        );

        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );
    }

    public HistoryEntry record(
            UUID playerId,
            HistoryCategory category,
            String title,
            String details,
            long amount
    ) {
        HistoryEntry entry = HistoryEntry.create(
                playerId,
                category,
                title,
                details,
                amount
        );

        database.getTransactions().execute(connection -> {
            repository.insert(connection, entry);
            return null;
        });

        return entry;
    }

    /**
     * Ghi History tối đa một lần cho mỗi idempotency key.
     *
     * Dùng transaction ID của Economy làm key để một giao dịch
     * bán không tạo ra nhiều dòng History khi thao tác được gọi lại.
     *
     * @return true nếu ghi mới, false nếu key đã được ghi trước đó.
     */
    public boolean recordOnce(
            String idempotencyKey,
            UUID playerId,
            HistoryCategory category,
            String title,
            String details,
            long amount
    ) {
        if (idempotencyKey == null
                || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException(
                    "History idempotency key cannot be blank."
            );
        }

        Objects.requireNonNull(
                playerId,
                "playerId"
        );

        Objects.requireNonNull(
                category,
                "category"
        );

        String normalizedKey = idempotencyKey.trim();

        UUID historyId = UUID.nameUUIDFromBytes(
                ("PSCore:History:" + normalizedKey)
                        .getBytes(StandardCharsets.UTF_8)
        );

        HistoryEntry entry = new HistoryEntry(
                historyId,
                playerId,
                category,
                title,
                details,
                amount,
                System.currentTimeMillis()
        );

        return database.getTransactions().execute(
                connection -> repository.insertIfAbsent(
                        connection,
                        entry
                )
        );
    }

    /**
     * Ghi History khi người chơi chết.
     * Nếu có người chơi khác hạ gục, ghi DIE và KILL
     * trong cùng một SQLite transaction.
     */
    public void recordDeathAndKill(
            UUID victimId,
            String victimName,
            UUID killerId,
            String killerName
    ) {
        Objects.requireNonNull(
                victimId,
                "victimId"
        );

        String safeVictimName = safePlayerName(
                victimName,
                victimId
        );

        if (killerId == null || killerId.equals(victimId)) {
            HistoryEntry death = HistoryEntry.create(
                    victimId,
                    HistoryCategory.DIE,
                    "Bạn đã chết",
                    "Người chơi " + safeVictimName
                            + " đã chết.",
                    0L
            );

            database.getTransactions().execute(connection -> {
                repository.insert(connection, death);
                return null;
            });

            return;
        }

        String safeKillerName = safePlayerName(
                killerName,
                killerId
        );

        HistoryEntry death = HistoryEntry.create(
                victimId,
                HistoryCategory.DIE,
                "Bạn đã bị hạ gục",
                "Bạn bị " + safeKillerName + " hạ gục.",
                0L
        );

        HistoryEntry kill = HistoryEntry.create(
                killerId,
                HistoryCategory.KILL,
                "Bạn đã hạ gục người chơi",
                "Bạn đã hạ " + safeVictimName + ".",
                0L
        );

        database.getTransactions().execute(connection -> {
            repository.insert(connection, death);
            repository.insert(connection, kill);
            return null;
        });
    }

    /**
     * Ghi History khi người chơi thoát máy chủ trong Combat Tag.
     * Statistics được xử lý ở module Combat Tag / Statistics.
     */
    public void recordCombatLogDeath(
            UUID victimId,
            String victimName,
            UUID killerId,
            String killerName
    ) {
        Objects.requireNonNull(
                victimId,
                "victimId"
        );

        String safeVictimName = safePlayerName(
                victimName,
                victimId
        );

        if (killerId == null || killerId.equals(victimId)) {
            HistoryEntry death = HistoryEntry.create(
                    victimId,
                    HistoryCategory.DIE,
                    "Thoát khi đang chiến đấu",
                    "Bạn đã thoát máy chủ khi đang bị Combat Tag.",
                    0L
            );

            database.getTransactions().execute(connection -> {
                repository.insert(connection, death);
                return null;
            });

            return;
        }

        String safeKillerName = safePlayerName(
                killerName,
                killerId
        );

        HistoryEntry death = HistoryEntry.create(
                victimId,
                HistoryCategory.DIE,
                "Thoát khi đang chiến đấu",
                "Bạn thoát máy chủ khi đang bị "
                        + safeKillerName
                        + " tấn công. Vật phẩm bị làm rơi.",
                0L
        );

        HistoryEntry kill = HistoryEntry.create(
                killerId,
                HistoryCategory.KILL,
                "Được tính Kill do Combat Log",
                safeVictimName
                        + " đã thoát khi đang chiến đấu với bạn.",
                0L
        );

        database.getTransactions().execute(connection -> {
            repository.insert(connection, death);
            repository.insert(connection, kill);
            return null;
        });
    }

    public List<HistoryEntry> findRecent(
            UUID playerId,
            HistoryCategory category,
            int limit,
            int offset
    ) {
        Objects.requireNonNull(
                playerId,
                "playerId"
        );

        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException(
                    "Limit must be between 1 and 100."
            );
        }

        if (offset < 0) {
            throw new IllegalArgumentException(
                    "Offset cannot be negative."
            );
        }

        try (Connection connection = database.getConnection()) {
            return repository.findRecent(
                    connection,
                    playerId,
                    category,
                    limit,
                    offset
            );

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load player history.",
                    exception
            );
        }
    }

    public long count(
            UUID playerId,
            HistoryCategory category
    ) {
        Objects.requireNonNull(
                playerId,
                "playerId"
        );

        try (Connection connection = database.getConnection()) {
            return repository.count(
                    connection,
                    playerId,
                    category
            );

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not count player history.",
                    exception
            );
        }
    }

    private String safePlayerName(
            String name,
            UUID playerId
    ) {
        if (name != null && !name.isBlank()) {
            return name.trim();
        }

        return playerId.toString();
    }
        }
