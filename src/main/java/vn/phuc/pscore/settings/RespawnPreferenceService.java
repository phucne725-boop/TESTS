package vn.phuc.pscore.settings;

import java.util.Objects;
import java.util.UUID;

public final class RespawnPreferenceService {

    private final RespawnPreferenceRepository repository;

    public RespawnPreferenceService(
            RespawnPreferenceRepository repository
    ) {
        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );
    }

    public boolean isSpawnEnabled(UUID playerId) {
        return repository.isRespawnToSpawn(playerId);
    }

    public boolean toggle(UUID playerId) {
        return repository.toggle(playerId);
    }
}
