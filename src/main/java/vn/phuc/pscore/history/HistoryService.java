package vn.phuc.pscore.history;

import vn.phuc.pscore.database.DatabaseManager;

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
        this.database = Objects.requireNonNull(database);
        this.repository = Objects.requireNonNull(repository);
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
     * Records a normal player death.
     * If another player caused the death, both DIE and KILL entries
     * are inserted in the same SQLite transaction.
     */
    public void recordDeathAndKill(
            UUID victimId,
            String victimName,
            UUID killerId,
            String killerName
    ) {
        Objects.requireNonNull(victimId, "victimId");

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
     * Records a death caused by combat logging.
     * This method records History only; Statistics are handled by
     * the Combat Tag / Statistics integration.
     */
    public void recordCombatLogDeath(
            UUID victimId,
            String victimName,
            UUID killerId,
            String killerName
    ) {
        Objects.requireNonNull(victimId, "victimId");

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
                "Bạn thoát máy chủ khi đang bị " + safeKillerName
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
        Objects.requireNonNull(playerId, "playerId");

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
        Objects.requireNonNull(playerId, "playerId");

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
