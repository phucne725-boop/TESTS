package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.EconomyTransaction;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.SqliteTransactionRepository;
import vn.phuc.pscore.economy.TransactionStatus;
import vn.phuc.pscore.economy.TransactionType;
import vn.phuc.pscore.settings.CommunicationSettingsAccess;
import vn.phuc.pscore.settings.SettingsAccess;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Resets one player's PSCore and Minecraft persistent data without replacing
 * the SQLite database or touching another player's records.
 *
 * Shared trade checkpoints are preserved. Active bounties on the reset target
 * are refunded to their original contributors in the same SQLite transaction.
 * A reset is refused while an unresolved trade, delivery recovery, or active
 * duel could make deleting the target's data unsafe.
 */
public final class PlayerDataResetService {

    private final Plugin plugin;
    private final DatabaseManager database;

    public PlayerDataResetService(Plugin plugin, DatabaseManager database) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.database = Objects.requireNonNull(database, "database");
    }

    /** Performs a read-only preflight so an online target need not be kicked on failure. */
    public void validate(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        try (Connection connection = database.getConnection()) {
            checkResetSafety(connection, playerId);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Không thể kiểm tra dữ liệu trước khi reset.",
                    exception
            );
        }
    }

    /**
     * Deletes target-owned game data. The caller must ensure the player is
     * offline first so quit listeners cannot write the old snapshot back.
     */
    public void reset(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        if (Bukkit.getPlayer(playerId) != null) {
            throw new IllegalStateException(
                    "Người chơi vẫn đang trực tuyến; chưa thể reset dữ liệu an toàn."
            );
        }

        List<FileBackup> backups = stagePlayerFiles(playerId);
        try {
            database.getTransactions().execute(connection -> {
                checkResetSafety(connection, playerId);
                resetDatabaseRows(connection, playerId);
                return null;
            });
        } catch (RuntimeException exception) {
            restoreFiles(backups, exception);
            throw exception;
        }

        discardBackups(backups);
        unloadPlayerCaches(playerId);
    }

    private void checkResetSafety(Connection connection, UUID playerId)
            throws SQLException {
        String uuid = playerId.toString();

        if (tableExists(connection, "ps_auction_purchase_history")
                && hasRow(connection, """
                SELECT 1 FROM ps_auction_purchase_history
                WHERE (buyer_uuid = ? OR seller_uuid = ?)
                  AND (status IN ('PENDING', 'NEEDS_REVIEW')
                       OR rollback_requested = 1)
                LIMIT 1
                """, uuid, uuid)) {
            throw new IllegalStateException(
                    "Người chơi đang có giao dịch AH chưa quyết toán hoặc cần kiểm tra. Hãy khôi phục giao dịch trước khi reset."
            );
        }

        if (tableExists(connection, "ps_auction_reservations")
                && tableExists(connection, "auction_listings")
                && hasRow(connection, """
                SELECT 1
                FROM ps_auction_reservations r
                LEFT JOIN auction_listings l ON l.listing_id = r.listing_id
                WHERE r.buyer_uuid = ? OR l.seller_uuid = ?
                LIMIT 1
                """, uuid, uuid)) {
            throw new IllegalStateException(
                    "Người chơi đang có listing AH được giữ chỗ. Hãy để giao dịch kết thúc hoặc khôi phục trước khi reset."
            );
        }

        if (tableExists(connection, "order_delivery_records")
                && tableExists(connection, "player_orders")
                && hasRow(connection, """
                SELECT 1
                FROM order_delivery_records d
                LEFT JOIN player_orders o ON o.order_id = d.order_id
                WHERE (d.supplier_uuid = ? OR o.owner_uuid = ?)
                  AND (COALESCE(d.stage, 'NEEDS_REVIEW') <> 'SETTLED'
                       OR COALESCE(d.claim_status, 'UNAVAILABLE')
                            IN ('CLAIMING', 'NEEDS_REVIEW')
                       OR COALESCE(d.claim_reserved_amount, 0) > 0)
                LIMIT 1
                """, uuid, uuid)) {
            throw new IllegalStateException(
                    "Người chơi đang có Order giao hàng chưa quyết toán hoặc cần kiểm tra. Hãy xử lý delivery trước khi reset."
            );
        }

        if (tableExists(connection, "duel_matches")
                && hasRow(connection, """
                SELECT 1 FROM duel_matches
                WHERE (player_a = ? OR player_b = ?)
                  AND state IN ('ACTIVE', 'RUNNING', 'IN_PROGRESS')
                LIMIT 1
                """, uuid, uuid)) {
            throw new IllegalStateException(
                    "Người chơi đang trong Duel. Hãy kết thúc trận trước khi reset tài khoản."
            );
        }

        // Check contribution history before asking the player to confirm or
        // disconnecting them. The same validation is repeated inside reset's
        // write transaction to protect against changes between preflight and commit.
        validateActiveBountyRefund(connection, uuid);
    }

    private void resetDatabaseRows(Connection connection, UUID playerId)
            throws SQLException {
        String uuid = playerId.toString();

        deleteOwnedOrderRows(connection, uuid);
        deleteOwnedAuctionRows(connection, uuid);
        transferOrDeleteOwnedTeams(connection, uuid);

        deleteWhere(connection, "player_blocks", "blocker_uuid", uuid);
        deleteWhere(connection, "player_blocks", "blocked_uuid", uuid);
        deleteWhere(connection, "player_spawn_egg_rules", "player_uuid", uuid);
        deleteWhere(connection, "player_settings", "player_uuid", uuid);
        deleteWhere(connection, "player_pay_settings", "player_uuid", uuid);
        deleteWhere(connection, "player_communication_settings", "player_uuid", uuid);
        deleteWhere(connection, "player_respawn_preferences", "player_uuid", uuid);
        deleteWhere(connection, "player_kit_state", "player_uuid", uuid);
        deleteWhere(connection, "player_roles", "player_uuid", uuid);
        deleteWhere(connection, "player_history", "player_uuid", uuid);
        deleteWhere(connection, "shop_purchase_history", "player_uuid", uuid);
        deleteWhere(connection, "player_last_locations", "player_uuid", uuid);
        deleteWhere(connection, "duel_player_recovery", "player_uuid", uuid);
        deleteWhere(connection, "player_homes", "player_uuid", uuid);
        deleteWhere(connection, "player_stats", "uuid", uuid);
        refundActiveBounties(connection, uuid);
        resetEconomyAccountAfterBountyRefund(connection, uuid);
        deleteWhere(connection, "auth_accounts", "player_uuid", uuid);

        /*
         * Deliberately retained:
         * - player_bans and suspect_evidence (moderation/safety records)
         * - settled bounty contribution rows, which remain as financial audit
         *   records after a claim or reset refund
         * - transaction_journal and transaction_events (shared financial audit)
         * - completed AH purchase/sale receipts, because each row belongs to
         *   both counterparties, not only the player being reset
         * - deliveries supplied by this player for another player's Order
         *   when those deliveries are already SETTLED, because the recipient
         *   still owns the right to claim the accepted items.
         */
    }

    private void refundActiveBounties(Connection connection, String targetUuid)
            throws SQLException {
        if (!tableExists(connection, "player_bounties")) {
            return;
        }

        long bountyAmount;
        String targetName;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT target_name, amount
                FROM player_bounties
                WHERE target_uuid = ?
                """)) {
            statement.setString(1, targetUuid);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return;
                }
                targetName = result.getString("target_name");
                bountyAmount = result.getLong("amount");
            }
        }

        if (!tableExists(connection, "bounty_contributions")) {
            throw new IllegalStateException(
                    "Không thể reset: chưa có dữ liệu người góp bounty để hoàn tiền an toàn."
            );
        }

        List<RefundShare> shares = loadActiveBountyRefundShares(
                connection, targetUuid, bountyAmount
        );

        long now = System.currentTimeMillis() / 1000L;
        SqliteTransactionRepository transactions =
                new SqliteTransactionRepository();

        for (RefundShare share : shares) {
            if (share.contributorUuid().equals(targetUuid)) {
                throw new IllegalStateException(
                        "Dữ liệu bounty không hợp lệ: người bị reset là người góp bounty."
                );
            }

            execute(connection, """
                    INSERT OR IGNORE INTO player_accounts
                        (uuid, username, balance, created_at, updated_at)
                    VALUES (?, ?, 0, ?, ?)
                    """,
                    share.contributorUuid(),
                    share.contributorName(),
                    now,
                    now
            );

            long currentBalance;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT balance FROM player_accounts WHERE uuid = ?")) {
                statement.setString(1, share.contributorUuid());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        throw new IllegalStateException(
                                "Không thể khôi phục tài khoản người góp bounty "
                                        + share.contributorUuid()
                        );
                    }
                    currentBalance = result.getLong("balance");
                }
            }

            final long newBalance;
            try {
                newBalance = Math.addExact(currentBalance, share.amount());
            } catch (ArithmeticException exception) {
                throw new IllegalStateException(
                        "Số dư sau khi hoàn bounty vượt giới hạn của tài khoản "
                                + share.contributorName(),
                        exception
                );
            }

            execute(connection, """
                    UPDATE player_accounts
                    SET balance = ?, updated_at = ?
                    WHERE uuid = ?
                    """,
                    newBalance,
                    now,
                    share.contributorUuid()
            );

            UUID transactionId = UUID.randomUUID();
            transactions.insert(connection, new EconomyTransaction(
                    transactionId,
                    UUID.fromString(targetUuid),
                    UUID.fromString(share.contributorUuid()),
                    Money.of(share.amount()),
                    TransactionType.SYSTEM_REWARD,
                    TransactionStatus.PENDING,
                    "Bounty refund after target account reset: " + targetName,
                    Instant.ofEpochSecond(now)
            ));
            transactions.updateStatus(
                    connection,
                    transactionId,
                    TransactionStatus.COMPLETED,
                    now
            );
        }

        execute(connection, """
                UPDATE bounty_contributions
                SET status = 'REFUNDED'
                WHERE target_uuid = ? AND status = 'ACTIVE'
                """, targetUuid);
        execute(connection,
                "DELETE FROM player_bounties WHERE target_uuid = ?",
                targetUuid
        );
    }

    private void validateActiveBountyRefund(Connection connection, String targetUuid)
            throws SQLException {
        if (!tableExists(connection, "player_bounties")) {
            return;
        }

        Long bountyAmount = null;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT amount FROM player_bounties WHERE target_uuid = ?")) {
            statement.setString(1, targetUuid);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    bountyAmount = result.getLong("amount");
                }
            }
        }
        if (bountyAmount == null) {
            return;
        }

        List<RefundShare> shares = loadActiveBountyRefundShares(
                connection, targetUuid, bountyAmount
        );
        for (RefundShare share : shares) {
            final UUID contributorId;
            try {
                contributorId = UUID.fromString(share.contributorUuid());
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException(
                        "Dữ liệu bounty có UUID người góp không hợp lệ.",
                        exception
                );
            }
            if (contributorId.toString().equals(targetUuid)) {
                throw new IllegalStateException(
                        "Dữ liệu bounty không hợp lệ: người bị reset là người góp bounty."
                );
            }

            long currentBalance = 0L;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT balance FROM player_accounts WHERE uuid = ?")) {
                statement.setString(1, contributorId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    if (result.next()) {
                        currentBalance = result.getLong("balance");
                    }
                }
            }
            try {
                Math.addExact(currentBalance, share.amount());
            } catch (ArithmeticException exception) {
                throw new IllegalStateException(
                        "Số dư sau khi hoàn bounty vượt giới hạn của tài khoản "
                                + share.contributorName(),
                        exception
                );
            }
        }
    }

    private List<RefundShare> loadActiveBountyRefundShares(
            Connection connection,
            String targetUuid,
            long bountyAmount
    ) throws SQLException {
        if (!tableExists(connection, "bounty_contributions")) {
            throw new IllegalStateException(
                    "Không thể reset: chưa có dữ liệu người góp bounty để hoàn tiền an toàn."
            );
        }

        List<RefundShare> shares = new ArrayList<>();
        long recordedTotal = 0L;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT contributor_uuid,
                       COALESCE(MAX(contributor_name), contributor_uuid) AS contributor_name,
                       SUM(amount) AS refund_amount,
                       MIN(created_at) AS first_contribution
                FROM bounty_contributions
                WHERE target_uuid = ? AND status = 'ACTIVE'
                GROUP BY contributor_uuid
                ORDER BY first_contribution ASC, contributor_uuid ASC
                """)) {
            statement.setString(1, targetUuid);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    long amount = result.getLong("refund_amount");
                    if (amount <= 0L) {
                        throw new IllegalStateException(
                                "Bounty contribution has an invalid refund amount."
                        );
                    }
                    recordedTotal = Math.addExact(recordedTotal, amount);
                    shares.add(new RefundShare(
                            result.getString("contributor_uuid"),
                            result.getString("contributor_name"),
                            amount
                    ));
                }
            }
        } catch (ArithmeticException exception) {
            throw new IllegalStateException(
                    "Tổng tiền hoàn bounty vượt giới hạn số nguyên.",
                    exception
            );
        }

        if (shares.isEmpty() || recordedTotal != bountyAmount) {
            throw new IllegalStateException(
                    "Không thể reset: dữ liệu người góp bounty không khớp số tiền đang treo "
                            + "(" + recordedTotal + "/" + bountyAmount + "). "
                            + "Bounty được giữ nguyên để tránh hoàn sai tiền."
            );
        }
        return List.copyOf(shares);
    }

    private void resetEconomyAccountAfterBountyRefund(
            Connection connection,
            String uuid
    ) throws SQLException {
        if (tableExists(connection, "player_bounties")
                && hasRow(connection,
                "SELECT 1 FROM player_bounties WHERE target_uuid = ? LIMIT 1",
                uuid)) {
            throw new IllegalStateException(
                    "Không thể reset vì bounty đang hoạt động chưa được hoàn."
            );
        }
        deleteWhere(connection, "player_accounts", "uuid", uuid);
    }

    private void deleteOwnedOrderRows(Connection connection, String uuid)
            throws SQLException {
        if (!tableExists(connection, "player_orders")) {
            return;
        }

        execute(connection, """
                DELETE FROM order_delivery_records
                WHERE order_id IN (
                    SELECT order_id FROM player_orders WHERE owner_uuid = ?
                )
                """, uuid);
        execute(connection, """
                DELETE FROM order_money_escrow
                WHERE owner_uuid = ?
                """, uuid);
        execute(connection,
                "DELETE FROM player_orders WHERE owner_uuid = ?",
                uuid
        );
    }

    private void deleteOwnedAuctionRows(Connection connection, String uuid)
            throws SQLException {
        if (!tableExists(connection, "auction_listings")) {
            return;
        }

        execute(connection, """
                DELETE FROM item_escrow
                WHERE owner_uuid = ?
                   OR transaction_id IN (
                        SELECT listing_id FROM auction_listings WHERE seller_uuid = ?
                   )
                """, uuid, uuid);
        execute(connection,
                "DELETE FROM auction_listings WHERE seller_uuid = ?",
                uuid
        );
    }

    private void transferOrDeleteOwnedTeams(Connection connection, String uuid)
            throws SQLException {
        if (!tableExists(connection, "cluster_teams")
                || !tableExists(connection, "cluster_team_members")) {
            return;
        }

        List<TeamKey> ownedTeams = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT cluster_id, team_id
                FROM cluster_teams
                WHERE owner_uuid = ?
                """)) {
            statement.setString(1, uuid);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    ownedTeams.add(new TeamKey(
                            result.getString("cluster_id"),
                            result.getString("team_id")
                    ));
                }
            }
        }

        long now = System.currentTimeMillis();
        for (TeamKey team : ownedTeams) {
            String successor = null;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT player_uuid
                    FROM cluster_team_members
                    WHERE cluster_id = ? AND team_id = ?
                      AND player_uuid <> ?
                    ORDER BY CASE member_role
                        WHEN 'DEPUTY' THEN 0
                        WHEN 'MEMBER' THEN 1
                        ELSE 2
                    END, joined_at ASC, player_name COLLATE NOCASE ASC
                    LIMIT 1
                    """)) {
                statement.setString(1, team.clusterId());
                statement.setString(2, team.teamId());
                statement.setString(3, uuid);
                try (ResultSet result = statement.executeQuery()) {
                    if (result.next()) {
                        successor = result.getString("player_uuid");
                    }
                }
            }

            if (successor == null) {
                execute(connection,
                        "DELETE FROM cluster_teams WHERE cluster_id = ? AND team_id = ?",
                        team.clusterId(), team.teamId());
            } else {
                execute(connection, """
                        UPDATE cluster_teams
                        SET owner_uuid = ?, updated_at = ?
                        WHERE cluster_id = ? AND team_id = ?
                        """, successor, now, team.clusterId(), team.teamId());
                execute(connection, """
                        UPDATE cluster_team_members
                        SET member_role = 'OWNER'
                        WHERE cluster_id = ? AND team_id = ? AND player_uuid = ?
                        """, team.clusterId(), team.teamId(), successor);
            }
        }

        execute(connection,
                "DELETE FROM cluster_team_members WHERE player_uuid = ?",
                uuid
        );
    }

    private List<FileBackup> stagePlayerFiles(UUID playerId) {
        List<Path> sources = new ArrayList<>();
        Path pluginData = plugin.getDataFolder().toPath();

        // PSCore state files: cluster snapshots and the inventory snapshot
        // that Auth would otherwise restore after the next login.
        sources.add(pluginData.resolve("cluster-state").resolve(playerId.toString()));
        sources.add(pluginData.resolve("auth-player-snapshots")
                .resolve(playerId + ".yml"));
        sources.add(pluginData.resolve("auth-player-snapshots")
                .resolve(playerId + ".yml.tmp"));

        String fileName = playerId + ".dat";
        String oldFileName = playerId + ".dat_old";
        String jsonName = playerId + ".json";
        Set<Path> worldFolders = new LinkedHashSet<>();

        for (World world : Bukkit.getWorlds()) {
            worldFolders.add(
                    world.getWorldFolder().toPath().toAbsolutePath().normalize()
            );
        }

        // Include unloaded cluster worlds too. Bukkit.getWorlds() alone would
        // miss player files for an unloaded Nether/End/Survival world.
        Path worldContainer = plugin.getServer().getWorldContainer().toPath();
        if (Files.isDirectory(worldContainer)) {
            try (var children = Files.list(worldContainer)) {
                children.filter(Files::isDirectory)
                        .map(path -> path.toAbsolutePath().normalize())
                        .forEach(worldFolders::add);
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Không thể liệt kê thư mục thế giới để reset dữ liệu người chơi.",
                        exception
                );
            }
        }

        for (Path folder : worldFolders) {
            sources.add(folder.resolve("playerdata").resolve(fileName));
            sources.add(folder.resolve("playerdata").resolve(oldFileName));
            sources.add(folder.resolve("advancements").resolve(jsonName));
            sources.add(folder.resolve("stats").resolve(jsonName));
        }

        List<FileBackup> backups = new ArrayList<>();
        try {
            for (Path source : sources) {
                if (!Files.exists(source)) {
                    continue;
                }
                Path backup = source.resolveSibling(
                        source.getFileName() + ".pscore-reset-" + UUID.randomUUID()
                );
                Files.move(source, backup, StandardCopyOption.REPLACE_EXISTING);
                backups.add(new FileBackup(source, backup));
            }
            return List.copyOf(backups);
        } catch (IOException exception) {
            IllegalStateException failure = new IllegalStateException(
                    "Không thể sao lưu tạm dữ liệu file trước khi reset.",
                    exception
            );
            restoreFiles(backups, failure);
            throw failure;
        }
    }

    private void unloadPlayerCaches(UUID playerId) {
        SettingsAccess.unload(playerId);
        CommunicationSettingsAccess.unload(playerId);

        if (plugin instanceof PSCore core) {
            // Quit listeners normally stop this tracker before reset. This is
            // a final defensive cleanup for an interrupted/partial session.
            core.getStatisticsManager().getPlaytimeTracker().stop(playerId);
        }
    }

    private void restoreFiles(
            List<FileBackup> backups,
            RuntimeException original
    ) {
        for (int index = backups.size() - 1; index >= 0; index--) {
            FileBackup backup = backups.get(index);
            try {
                if (Files.exists(backup.backup())) {
                    Files.createDirectories(backup.original().getParent());
                    Files.move(
                            backup.backup(),
                            backup.original(),
                            StandardCopyOption.REPLACE_EXISTING
                    );
                }
            } catch (IOException restoreException) {
                original.addSuppressed(restoreException);
                plugin.getLogger().severe(
                        "Could not restore player file after failed reset: "
                                + backup.original()
                );
            }
        }
    }

    private void discardBackups(List<FileBackup> backups) {
        for (FileBackup backup : backups) {
            try {
                deleteTree(backup.backup());
            } catch (IOException exception) {
                plugin.getLogger().warning(
                        "Player reset succeeded, but temporary backup could not be removed: "
                                + backup.backup()
                );
            }
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        if (!Files.isDirectory(path)) {
            Files.deleteIfExists(path);
            return;
        }
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(
                    Path file,
                    BasicFileAttributes attrs
            ) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(
                    Path directory,
                    IOException exception
            ) throws IOException {
                if (exception != null) {
                    throw exception;
                }
                Files.deleteIfExists(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static boolean hasRow(
            Connection connection,
            String sql,
            String... values
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) {
                statement.setString(index + 1, values[index]);
            }
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static boolean tableExists(
            Connection connection,
            String table
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT 1 FROM sqlite_master
                WHERE type = 'table' AND name = ?
                LIMIT 1
                """)) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static void deleteWhere(
            Connection connection,
            String table,
            String column,
            String uuid
    ) throws SQLException {
        if (tableExists(connection, table)) {
            execute(
                    connection,
                    "DELETE FROM " + table + " WHERE " + column + " = ?",
                    uuid
            );
        }
    }

    private static void execute(
            Connection connection,
            String sql,
            Object... values
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) {
                Object value = values[index];
                if (value instanceof String string) {
                    statement.setString(index + 1, string);
                } else if (value instanceof Long number) {
                    statement.setLong(index + 1, number);
                } else if (value instanceof Integer number) {
                    statement.setInt(index + 1, number);
                } else {
                    statement.setObject(index + 1, value);
                }
            }
            statement.executeUpdate();
        }
    }

    private record TeamKey(String clusterId, String teamId) { }

    private record FileBackup(Path original, Path backup) { }

    private record RefundShare(
            String contributorUuid,
            String contributorName,
            long amount
    ) { }
}
