package vn.phuc.pscore.shop;

import org.bukkit.Material;
import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class ShopHistoryRepository {

    private final DatabaseManager database;

    public ShopHistoryRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database);
    }

    public void record(
            UUID playerId,
            String playerName,
            Material material,
            int amount,
            long unitPrice
    ) {
        if (amount <= 0 || unitPrice <= 0) {
            throw new IllegalArgumentException(
                    "Amount and unit price must be positive."
            );
        }

        long total = Math.multiplyExact(unitPrice, amount);

        String sql = """
                INSERT INTO shop_purchase_history(
                    purchase_id,
                    player_uuid,
                    player_name,
                    material_key,
                    amount,
                    unit_price,
                    total_price,
                    created_at
                )
                VALUES(?,?,?,?,?,?,?,?)
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, playerId.toString());
            statement.setString(3, playerName);
            statement.setString(4, material.name());
            statement.setInt(5, amount);
            statement.setLong(6, unitPrice);
            statement.setLong(7, total);
            statement.setLong(8, Instant.now().getEpochSecond());

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save shop purchase history.",
                    exception
            );
        }
    }

    public List<String> recent(UUID playerId, int limit) {
        String sql = """
                SELECT material_key, amount, total_price, created_at
                FROM shop_purchase_history
                WHERE player_uuid = ?
                ORDER BY created_at DESC
                LIMIT ?
                """;

        List<String> rows = new ArrayList<>();

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());
            statement.setInt(2, Math.max(1, Math.min(50, limit)));

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(
                            result.getInt("amount")
                                    + "x "
                                    + result.getString("material_key")
                                    + " - "
                                    + result.getLong("total_price")
                                    + "$ - "
                                    + Instant.ofEpochSecond(
                                            result.getLong("created_at")
                                    )
                    );
                }
            }

            return List.copyOf(rows);

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load shop history.",
                    exception
            );
        }
    }
}
