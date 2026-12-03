package vn.phuc.pscore.home;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HomeRepository {

    Optional<HomeLocation> find(
            UUID playerId,
            String homeKey
    );

    List<HomeLocation> findAll(UUID playerId);

    void save(HomeLocation home);

    boolean delete(
            UUID playerId,
            String homeKey
    );

    boolean rename(
            UUID playerId,
            String oldKey,
            String newKey
    );

    int count(UUID playerId);
}
