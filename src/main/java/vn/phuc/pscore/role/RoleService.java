package vn.phuc.pscore.role;

import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Persists a player's single active staff/display role. */
public final class RoleService implements PSCore.FeatureModule {

    private RoleRepository repository;

    public RoleService() {
    }

    public RoleService(RoleRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");
        if (repository == null) {
            repository = new SqliteRoleRepository(plugin.getDatabaseManager());
        }
    }

    @Override
    public void disable() {
        // SQLite connections are short-lived and closed by each repository call.
    }

    public RoleAssignment assign(
            UUID playerId,
            RoleDefinition definition,
            UUID assignedBy,
            Instant expiresAt
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(definition, "definition");

        Instant now = Instant.now();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("Role expiry must be in the future.");
        }

        RoleAssignment assignment = new RoleAssignment(
                playerId,
                definition.id(),
                assignedBy,
                now,
                expiresAt
        );
        repository().save(assignment);
        return assignment;
    }

    public Optional<RoleAssignment> find(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        Optional<RoleAssignment> assignment = repository().find(playerId);

        if (assignment.isPresent() && assignment.get().isExpired(Instant.now())) {
            repository().delete(playerId);
            return Optional.empty();
        }
        return assignment;
    }

    public boolean hasRole(UUID playerId, String roleId) {
        if (playerId == null || roleId == null || roleId.isBlank()) {
            return false;
        }
        String expected = roleId.trim();
        return find(playerId)
                .map(assignment -> assignment.roleId().equalsIgnoreCase(expected))
                .orElse(false);
    }

    public boolean revoke(UUID playerId) {
        return repository().delete(Objects.requireNonNull(playerId, "playerId"));
    }

    public int removeExpired() {
        List<RoleAssignment> expired = repository().findExpired(Instant.now());
        int removed = 0;
        for (RoleAssignment assignment : expired) {
            if (repository().delete(assignment.playerId())) {
                removed++;
            }
        }
        return removed;
    }

    private RoleRepository repository() {
        if (repository == null) {
            throw new IllegalStateException("RoleService has not been enabled by PSCore.");
        }
        return repository;
    }
}
