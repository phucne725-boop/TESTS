package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;

public final class SqliteSellPriceAuditRepository
        implements SellPriceAuditRepository {

    private final DatabaseManager database;

    public SqliteSellPriceAuditRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public void append(SellPriceAuditEntry entry) {
        Objects.requireNonNull(entry);

        String sql = """
                INSERT INTO sell_price_audit (
                    audit_id,
                    material_key,
                    action,
                    previous_price,
                    new_price,
                    actor_uuid,
                    actor_name,
                    details,
                    created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, entry.getAuditId());
            statement.setString(2, entry.getMaterial().name());
            statement.setString(3, entry.getAction().name());

            setNullableLong(statement, 4, entry.getPreviousPrice());
            setNullableLong(statement, 5, entry.getNewPrice());

            if (entry.getActorUuid() == null) {
                statement.setNull(6, java.sql.Types.VARCHAR);
            } else {
                statement.setString(6, entry.getActorUuid().toString());
            }

            statement.setString(7, entry.getActorName());
            statement.setString(8, entry.getDetails());
            statement.setLong(9, entry.getCreatedAt());

            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not append sell price audit entry.",
                    exception
            );
        }
    }

    @Override
    public List<SellPriceAuditEntry> findByMaterial(
            Material material,
            int limit
    ) {
        Objects.requireNonNull(material);
        validateLimit(limit);

        return query("""
                SELECT *
                FROM sell_price_audit
                WHERE material_key = ?
                ORDER BY created_at DESC, audit_id DESC
                LIMIT ?
                """, material.name(), limit);
    }

    @Override
    public List<SellPriceAuditEntry> findByActor(
            UUID actorUuid,
            int limit
    ) {
        Objects.requireNonNull(actorUuid);
        validateLimit(limit);

        return query("""
                SELECT *
                FROM sell_price_audit
                WHERE actor_uuid = ?
                ORDER BY created_at DESC, audit_id DESC
                LIMIT ?
                """, actorUuid.toString(), limit);
    }

    @Override
    public Optional<SellPriceAuditEntry> findById(String auditId) {
        if (auditId == null || auditId.isBlank()) {
            throw new IllegalArgumentException("Invalid audit ID.");
        }

        List<SellPriceAuditEntry> result = query("""
                SELECT *
                FROM sell_price_audit
                WHERE audit_id = ?
                LIMIT 1
                """, auditId, 1);

        return result.stream().findFirst();
    }

    private List<SellPriceAuditEntry> query(
            String sql,
            String value,
            int limit
    ) {
        List<SellPriceAuditEntry> entries = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, value);

            if (sql.contains("LIMIT ?")) {
                statement.setInt(2, limit);
            }

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(map(result));
                }
            }

            return List.copyOf(entries);
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not query sell price audit history.",
                    exception
            );
        }
    }

    private SellPriceAuditEntry map(ResultSet result)
            throws SQLException {

        String materialKey = result.getString("material_key");
        Material material = Material.matchMaterial(materialKey);

        if (material == null || material.isAir()) {
            throw new DatabaseException(
                    "Invalid material in sell price audit: " + materialKey
            );
        }

        String actionName = result.getString("action");
        SellPriceAuditAction action;

        try {
            action = SellPriceAuditAction.valueOf(actionName);
        } catch (IllegalArgumentException exception) {
            throw new DatabaseException(
                    "Invalid sell price audit action: " + actionName,
                    exception
            );
        }

        String actorValue = result.getString("actor_uuid");
        UUID actorUuid = actorValue == null
                ? null
                : UUID.fromString(actorValue);

        return new SellPriceAuditEntry(
                result.getString("audit_id"),
                material,
                action,
                nullableLong(result, "previous_price"),
                nullableLong(result, "new_price"),
                actorUuid,
                result.getString("actor_name"),
                result.getString("details"),
                result.getLong("created_at")
        );
    }

    private static Long nullableLong(
            ResultSet result,
            String column
    ) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    private static void setNullableLong(
            PreparedStatement statement,
            int index,
            Long value
    ) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    private static void validateLimit(int limit) {
        if (limit < 1 || limit > 500) {
            throw new IllegalArgumentException(
                    "Audit query limit must be between 1 and 500."
            );
        }
    }
    }
