package vn.phuc.pscore.shop;

import org.bukkit.Material;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class ShopHistoryRepository {

    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("dd/MM HH:mm")
                    .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final DatabaseManager database;

    public ShopHistoryRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(
                database,
                "database"
        );
    }

    public void record(
            UUID playerId,
            String playerName,
            Material material,
            int amount,
            long unitPrice
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(material, "material");

        if (playerName == null || playerName.isBlank()) {
            throw new IllegalArgumentException(
                    "Player name is required."
            );
        }

        if (amount <= 0 || unitPrice <= 0) {
            throw new IllegalArgumentException(
                    "Amount and unit price must be positive."
            );
        }

        long total = Math.multiplyExact(
                unitPrice,
                amount
        );

        UUID purchaseId = UUID.randomUUID();
        long createdAt = Instant.now().getEpochSecond();

        database.getTransactions().execute(connection -> {
            insertLegacyHistory(
                    connection,
                    purchaseId,
                    playerId,
                    playerName,
                    material,
                    amount,
                    unitPrice,
                    total,
                    createdAt
            );

            insertUnifiedHistory(
                    connection,
                    purchaseId,
                    playerId,
                    material,
                    amount,
                    total,
                    createdAt * 1000L
            );

            return null;
        });
    }

    private void insertLegacyHistory(
            Connection connection,
            UUID purchaseId,
            UUID playerId,
            String playerName,
            Material material,
            int amount,
            long unitPrice,
            long total,
            long createdAt
    ) throws SQLException {
        String sql = """
                INSERT INTO shop_purchase_history (
                    purchase_id,
                    player_uuid,
                    player_name,
                    material_key,
                    amount,
                    unit_price,
                    total_price,
                    created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, purchaseId.toString());
            statement.setString(2, playerId.toString());
            statement.setString(3, playerName);
            statement.setString(4, material.name());
            statement.setInt(5, amount);
            statement.setLong(6, unitPrice);
            statement.setLong(7, total);
            statement.setLong(8, createdAt);
            statement.executeUpdate();
        }
    }

    private void insertUnifiedHistory(
            Connection connection,
            UUID purchaseId,
            UUID playerId,
            Material material,
            int amount,
            long total,
            long occurredAt
    ) throws SQLException {
        String sql = """
                INSERT OR IGNORE INTO player_history (
                    history_id,
                    player_uuid,
                    category,
                    title,
                    details,
                    amount,
                    occurred_at
                )
                VALUES (?, ?, 'SHOP', ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, purchaseId.toString());
            statement.setString(2, playerId.toString());
            statement.setString(3, "Mua vật phẩm trong Shop");
            statement.setString(
                    4,
                    "Đã mua " + amount + "x "
                            + material.name()
                            + " với tổng giá " + total + "$"
            );
            statement.setLong(5, total);
            statement.setLong(6, occurredAt);
            statement.executeUpdate();
        }
    }

    public List<String> recent(UUID playerId, int limit) {
        Objects.requireNonNull(playerId, "playerId");

        String sql = """
                SELECT material_key, amount, total_price, created_at
                FROM shop_purchase_history
                WHERE player_uuid = ?
                ORDER BY created_at DESC, purchase_id DESC
                LIMIT ?
                """;

        List<String> rows = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setInt(
                    2,
                    Math.max(1, Math.min(50, limit))
            );

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    long timestamp = result.getLong("created_at");

                    rows.add(
                            result.getInt("amount")
                                    + "x "
                                    + result.getString("material_key")
                                    + " - "
                                    + result.getLong("total_price")
                                    + "$ - "
                                    + DISPLAY_TIME.format(
                                            Instant.ofEpochSecond(timestamp)
                                    )
                    );
                }
            }

            return List.copyOf(rows);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load shop history.",
                    exception
            );
        }
    }
}
