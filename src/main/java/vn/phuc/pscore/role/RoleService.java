package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Persists exactly one active non-Owner role for each player. */
public final class RoleService implements PSCore.FeatureModule {

    private RoleRepository repository;
    private PSCore plugin;

    public RoleService() {
    }

    public RoleService(RoleRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        if (repository == null) {
            repository = new SqliteRoleRepository(plugin.getDatabaseManager());
        }
    }

    @Override
    public void disable() {
        // Repository operations use short-lived SQLite connections.
        plugin = null;
    }

    public RoleAssignment assign(
            UUID playerId,
            RoleDefinition definition,
            UUID assignedBy,
            Instant expiresAt
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(definition, "definition");

        if (definition.id().equalsIgnoreCase("owner")) {
            throw new IllegalArgumentException("Owner is assigned only through server OP.");
        }

        Instant now = Instant.now();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("Role expiry must be in the future.");
        }

        Optional<RoleAssignment> current = find(playerId);
        if (current.isPresent()) {
            throw new IllegalStateException(
                    "Player already has role '" + current.get().roleId()
                            + "'. Remove it with /staffunrole first."
            );
        }

        RoleAssignment assignment = new RoleAssignment(
                playerId,
                definition.id(),
                assignedBy,
                now,
                expiresAt
        );

        if (!repository().insert(assignment)) {
            throw new IllegalStateException(
                    "Player already has a role. Use /staffunrole first."
            );
        }

        fireChanged(assignment, RoleChangedEvent.ChangeType.ASSIGNED);
        return assignment;
    }

    public Optional<RoleAssignment> find(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        Optional<RoleAssignment> assignment = repository().find(playerId);

        if (assignment.isPresent() && assignment.get().isExpired(Instant.now())) {
            if (repository().delete(playerId)) {
                fireChanged(assignment.get(), RoleChangedEvent.ChangeType.REVOKED);
            }
            return Optional.empty();
        }
        return assignment;
    }

    public boolean hasRole(UUID playerId, String roleId) {
        if (playerId == null || roleId == null || roleId.isBlank()) {
            return false;
        }
        return find(playerId)
                .map(assignment -> assignment.roleId().equalsIgnoreCase(roleId.trim()))
                .orElse(false);
    }

    public boolean revoke(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        RoleAssignment previous = repository().find(playerId).orElse(null);
        boolean removed = repository().delete(playerId);
        if (removed && previous != null) {
            fireChanged(previous, RoleChangedEvent.ChangeType.REVOKED);
        }
        return removed;
    }

    /** Shortens the existing assignment without allowing a Discord command to extend it. */
    public RoleAssignment updateExpiry(UUID playerId, String expectedRoleId, Instant expiresAt) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(expectedRoleId, "expectedRoleId");
        Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(Instant.now())) {
            throw new IllegalArgumentException("Role expiry must be in the future.");
        }

        RoleAssignment current = find(playerId).orElseThrow(
                () -> new IllegalStateException("Player does not have an active role."));
        if (!current.roleId().equalsIgnoreCase(expectedRoleId)) {
            throw new IllegalStateException("Player currently has a different role.");
        }
        if (current.expiresAt() != null && expiresAt.isAfter(current.expiresAt())) {
            throw new IllegalArgumentException("This operation may only shorten the current role duration.");
        }
        if (!repository().updateExpiry(playerId, expiresAt)) {
            throw new IllegalStateException("Could not update the role expiry.");
        }

        RoleAssignment updated = new RoleAssignment(
                current.playerId(),
                current.roleId(),
                current.assignedBy(),
                current.assignedAt(),
                expiresAt
        );
        fireChanged(updated, RoleChangedEvent.ChangeType.UPDATED);
        return updated;
    }

    public int removeExpired() {
        List<RoleAssignment> expired = repository().findExpired(Instant.now());
        int removed = 0;
        for (RoleAssignment assignment : expired) {
            if (repository().delete(assignment.playerId())) {
                removed++;
                fireChanged(assignment, RoleChangedEvent.ChangeType.REVOKED);
            }
        }
        return removed;
    }


    private void fireChanged(RoleAssignment assignment, RoleChangedEvent.ChangeType type) {
        PSCore currentPlugin = plugin;
        if (currentPlugin == null || !currentPlugin.isEnabled()) {
            return;
        }
        Runnable publish = () -> Bukkit.getPluginManager().callEvent(
                new RoleChangedEvent(
                        assignment.playerId(),
                        assignment.roleId(),
                        type,
                        assignment.expiresAt()
                )
        );
        if (Bukkit.isPrimaryThread()) {
            publish.run();
        } else {
            Bukkit.getScheduler().runTask(currentPlugin, publish);
        }
    }

    private RoleRepository repository() {
        if (repository == null) {
            throw new IllegalStateException("RoleService has not been enabled by PSCore.");
        }
        return repository;
    }
}
