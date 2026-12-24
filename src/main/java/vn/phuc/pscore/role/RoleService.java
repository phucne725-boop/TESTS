package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Persists one primary role and an optional additional Donater role per player. */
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

        String roleId = RoleCombinationPolicy.normalize(definition.id());
        if (roleId.equals("owner")) {
            throw new IllegalArgumentException(
                    "Owner is assigned only through the server OP identity."
            );
        }

        Instant now = Instant.now();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("Role expiry must be in the future.");
        }

        List<RoleAssignment> current = findAll(playerId);
        if (!RoleCombinationPolicy.canAssign(current, roleId)) {
            throw new IllegalStateException(combinationError(current, roleId));
        }

        RoleAssignment assignment = new RoleAssignment(
                playerId,
                roleId,
                assignedBy,
                now,
                expiresAt
        );

        if (!repository().insert(assignment)) {
            // The database also enforces one primary role plus one Donater,
            // so simultaneous requests cannot bypass the combination policy.
            throw new IllegalStateException(
                    "The requested role conflicts with the player's existing role assignments."
            );
        }

        fireChanged(assignment, RoleChangedEvent.ChangeType.ASSIGNED);
        return assignment;
    }

    /** Returns the primary role, or Donater when it is the player's only role. */
    public Optional<RoleAssignment> find(UUID playerId) {
        return findAll(playerId).stream().findFirst();
    }

    /** Returns all active roles in primary-first order. */
    public List<RoleAssignment> findAll(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        Instant now = Instant.now();
        List<RoleAssignment> stored = repository().findAll(playerId);
        List<RoleAssignment> active = new ArrayList<>(stored.size());

        for (RoleAssignment assignment : stored) {
            if (assignment.isExpired(now)) {
                if (repository().delete(playerId, assignment.roleId())) {
                    fireChanged(assignment, RoleChangedEvent.ChangeType.REVOKED);
                }
            } else {
                active.add(assignment);
            }
        }

        active.sort(Comparator
                .comparing((RoleAssignment assignment) ->
                        RoleCombinationPolicy.isDonater(assignment.roleId()))
                .thenComparing(RoleAssignment::assignedAt)
                .thenComparing(RoleAssignment::roleId));
        return List.copyOf(active);
    }

    public Optional<RoleAssignment> findRole(UUID playerId, String roleId) {
        if (playerId == null || roleId == null || roleId.isBlank()) {
            return Optional.empty();
        }
        String normalized = RoleCombinationPolicy.normalize(roleId);
        return findAll(playerId).stream()
                .filter(assignment -> assignment.roleId().equals(normalized))
                .findFirst();
    }

    public boolean canAssign(UUID playerId, String roleId) {
        if (playerId == null || roleId == null || roleId.isBlank()) {
            return false;
        }
        return RoleCombinationPolicy.canAssign(findAll(playerId), roleId);
    }

    public boolean hasRole(UUID playerId, String roleId) {
        if (playerId == null || roleId == null || roleId.isBlank()) {
            return false;
        }
        String normalized = RoleCombinationPolicy.normalize(roleId);
        return findAll(playerId).stream()
                .anyMatch(assignment -> assignment.roleId().equals(normalized));
    }

    /** Backward-compatible revoke: removes the primary role only. */
    public boolean revoke(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        RoleAssignment primary = find(playerId).orElse(null);
        return primary != null && revoke(playerId, primary.roleId());
    }

    /** Removes exactly the requested role and preserves any other role. */
    public boolean revoke(UUID playerId, String roleId) {
        Objects.requireNonNull(playerId, "playerId");
        RoleAssignment previous = findRole(playerId, roleId).orElse(null);
        if (previous == null) {
            return false;
        }
        boolean removed = repository().delete(playerId, previous.roleId());
        if (removed) {
            fireChanged(previous, RoleChangedEvent.ChangeType.REVOKED);
        }
        return removed;
    }

    /** Shortens one assignment; it never extends a finite assignment. */
    public RoleAssignment updateExpiry(
            UUID playerId,
            String expectedRoleId,
            Instant expiresAt
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(expectedRoleId, "expectedRoleId");
        Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(Instant.now())) {
            throw new IllegalArgumentException("Role expiry must be in the future.");
        }

        RoleAssignment current = findRole(playerId, expectedRoleId).orElseThrow(
                () -> new IllegalStateException("Player does not have that active role."));
        if (current.expiresAt() != null && expiresAt.isAfter(current.expiresAt())) {
            throw new IllegalArgumentException(
                    "This operation may only shorten the current role duration."
            );
        }
        if (!repository().updateExpiry(playerId, current.roleId(), expiresAt)) {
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

    /** Changes one role's expiry; null converts the assignment to permanent. */
    public RoleAssignment setExpiry(
            UUID playerId,
            String expectedRoleId,
            Instant expiresAt
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(expectedRoleId, "expectedRoleId");
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) {
            throw new IllegalArgumentException("Role expiry must be in the future.");
        }

        RoleAssignment current = findRole(playerId, expectedRoleId).orElseThrow(
                () -> new IllegalStateException("Player does not have that active role."));
        if (Objects.equals(current.expiresAt(), expiresAt)) {
            return current;
        }
        if (!repository().updateExpiry(playerId, current.roleId(), expiresAt)) {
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
            if (repository().delete(assignment.playerId(), assignment.roleId())) {
                removed++;
                fireChanged(assignment, RoleChangedEvent.ChangeType.REVOKED);
            }
        }
        return removed;
    }

    private String combinationError(List<RoleAssignment> current, String requestedRoleId) {
        if (current.stream().anyMatch(assignment ->
                assignment.roleId().equals(requestedRoleId))) {
            return "Player already has role '" + requestedRoleId + "'.";
        }
        if (current.size() >= 2) {
            return "A player may have at most one primary role plus Donater.";
        }
        if (current.isEmpty()) {
            return "This role cannot be assigned.";
        }
        if (RoleCombinationPolicy.isDonater(requestedRoleId)
                || current.stream().anyMatch(assignment ->
                RoleCombinationPolicy.isDonater(assignment.roleId()))) {
            return "Donater may be combined with exactly one other role; other roles cannot be combined with each other.";
        }
        return "Only Donater may be combined with one other role.";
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
