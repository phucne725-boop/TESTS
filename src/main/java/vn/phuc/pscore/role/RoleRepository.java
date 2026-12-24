package vn.phuc.pscore.role;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence contract for one primary role plus the optional Donater role. */
public interface RoleRepository {

    /** Returns the primary role; Donater is returned only when it is the sole role. */
    Optional<RoleAssignment> find(UUID playerId);

    /** Returns every active persisted assignment, including Donater. */
    List<RoleAssignment> findAll(UUID playerId);

    /** Inserts one assignment without replacing another assignment. */
    boolean insert(RoleAssignment assignment);

    /** Deletes exactly the named role from the player. */
    boolean delete(UUID playerId, String roleId);

    /** Updates expiry for exactly the named role; null means permanent. */
    boolean updateExpiry(UUID playerId, String roleId, Instant expiresAt);

    List<RoleAssignment> findExpired(Instant now);
}
