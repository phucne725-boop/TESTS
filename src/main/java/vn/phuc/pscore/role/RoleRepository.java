package vn.phuc.pscore.role;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence contract for one active role per player. */
public interface RoleRepository {

    Optional<RoleAssignment> find(UUID playerId);

    /** Inserts only when the player has no stored role; never overwrites. */
    boolean insert(RoleAssignment assignment);

    boolean delete(UUID playerId);

    boolean updateExpiry(UUID playerId, Instant expiresAt);

    List<RoleAssignment> findExpired(Instant now);
}
