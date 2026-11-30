package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.economy.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Objects;

public final class SqliteSellPriceRepository
        implements SellPriceRepository {

    private final DatabaseManager database;

    public SqliteSellPriceRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public Optional<SellPriceEntry> find(Material material) {
        Objects.requireNonNull(material);

        String sql = """
                SELECT material_key, unit_price, enabled, updated_at
                FROM sell_prices
                WHERE material_key = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, material.name());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(map(result));
            }
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not find sell price for " + material.name(),
                    exception
            );
        }
    }

    @Override
    public Collection<SellPriceEntry> findAll() {
        String sql = """
                SELECT material_key, unit_price, enabled, updated_at
                FROM sell_prices
                ORDER BY material_key ASC
                """;

        List<SellPriceEntry> entries = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {
                entries.add(map(result));
            }

            return List.copyOf(entries);
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load sell price catalog.",
                    exception
            );
        }
    }

    @Override
    public void save(SellPriceEntry entry) {
        Objects.requireNonNull(entry);

        String sql = """
                INSERT INTO sell_prices
                    (material_key, unit_price, enabled, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(material_key) DO UPDATE SET
                    unit_price = excluded.unit_price,
                    enabled = excluded.enabled,
                    updated_at = excluded.updated_at
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, entry.getMaterial().name());
            statement.setLong(2, entry.getUnitPrice().getAmount());
            statement.setInt(3, entry.isEnabled() ? 1 : 0);
            statement.setLong(4, entry.getUpdatedAt());

            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save sell price for "
                            + entry.getMaterial().name(),
                    exception
            );
        }
    }

    @Override
    public boolean delete(Material material) {
        Objects.requireNonNull(material);

        String sql = """
                DELETE FROM sell_prices
                WHERE material_key = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, material.name());
            return statement.executeUpdate() > 0;
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not delete sell price for "
                            + material.name(),
                    exception
            );
        }
    }

    private SellPriceEntry map(ResultSet result)
            throws SQLException {

        String key = result.getString("material_key");
        Material material = Material.matchMaterial(key);

        if (material == null || material.isAir()) {
            throw new DatabaseException(
                    "Database contains an invalid sell material: " + key
            );
        }

        long amount = result.getLong("unit_price");
        boolean enabled = result.getInt("enabled") == 1;
        long updatedAt = result.getLong("updated_at");

        return new SellPriceEntry(
                material,
                Money.of(amount),
                enabled,
                updatedAt
        );
    }
        }
