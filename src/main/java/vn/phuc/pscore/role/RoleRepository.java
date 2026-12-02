
package vn.phuc.pscore.role;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepository {

    Optional<RoleAssignment> find(UUID playerId);

    void save(RoleAssignment assignment);

    boolean delete(UUID playerId);

    List<RoleAssignment> findExpired(Instant now);
}
