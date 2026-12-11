package vn.phuc.pscore.settings;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class SettingsService {

    private final PlayerSettingsRepository repository;
    private final MobSpawnPolicy mobSpawnPolicy = new MobSpawnPolicy();
    private final Map<UUID, PlayerSettings> cache = new HashMap<>();

    public SettingsService(PlayerSettingsRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public PlayerSettings get(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        return cache.computeIfAbsent(
                playerId,
                id -> repository.load(id)
                        .orElseGet(() -> PlayerSettings.defaults(id))
        );
    }

    private PlayerSettings update(
            UUID playerId,
            PlayerSettings updated
    ) {
        if (!playerId.equals(updated.playerId())) {
            throw new IllegalArgumentException(
                    "Settings belong to another player."
            );
        }

        repository.save(updated);
        cache.put(playerId, updated);
        return updated;
    }

    public boolean toggleMobSpawning(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean enabled = !current.mobSpawningEnabled();

        update(
                playerId,
                current.withMobSpawningEnabled(enabled)
        );

        return enabled;
    }

    public boolean toggleMonsterSpawning(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean enabled = !current.monsterSpawningEnabled();

        update(
                playerId,
                current.withMonsterSpawningEnabled(enabled)
        );

        return enabled;
    }

    public boolean toggleQuickBuy(UUID playerId) {
        return setQuickBuyEnabled(
                playerId,
                !get(playerId).quickBuyEnabled()
        );
    }

    public boolean setQuickBuyEnabled(UUID playerId, boolean enabled) {
        update(
                playerId,
                get(playerId).withQuickBuyEnabled(enabled)
        );
        return enabled;
    }

    public boolean toggleScoreboard(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean enabled = !current.scoreboardEnabled();

        update(
                playerId,
                current.withScoreboardEnabled(enabled)
        );

        return enabled;
    }

    public boolean setNightVision(UUID playerId, boolean enabled) {
        update(
                playerId,
                get(playerId).withNightVisionEnabled(enabled)
        );
        return enabled;
    }

    public boolean toggleSpawnEgg(
            UUID playerId,
            String materialName
    ) {
        PlayerSettings current = get(playerId);
        boolean disabled = !current.isSpawnEggDisabled(materialName);

        update(
                playerId,
                current.withSpawnEggDisabled(materialName, disabled)
        );

        return !disabled;
    }

    public boolean toggleTpAutoEnabled(UUID playerId) {
        PlayerSettings current = get(playerId);

        return setTpAutoEnabled(
                playerId,
                !current.tpAutoEnabled()
        );
    }

    public boolean setTpAutoEnabled(UUID playerId, boolean enabled) {
        update(
                playerId,
                get(playerId).withTpAutoEnabled(enabled)
        );
        return enabled;
    }

    public boolean toggleReceiveTpaRequests(UUID playerId) {
        return setReceiveTpaRequests(
                playerId,
                !get(playerId).receiveTpaRequests()
        );
    }

    public boolean setReceiveTpaRequests(UUID playerId, boolean enabled) {
        update(
                playerId,
                get(playerId).withReceiveTpaRequests(enabled)
        );
        return enabled;
    }

    public boolean toggleReceiveTpahereRequests(UUID playerId) {
        return setReceiveTpahereRequests(
                playerId,
                !get(playerId).receiveTpahereRequests()
        );
    }

    public boolean setReceiveTpahereRequests(
            UUID playerId,
            boolean enabled
    ) {
        update(
                playerId,
                get(playerId).withReceiveTpahereRequests(enabled)
        );
        return enabled;
    }

    public boolean isMobSpawningEnabled(UUID playerId) {
        return get(playerId).mobSpawningEnabled();
    }

    public boolean isMonsterSpawningEnabled(UUID playerId) {
        return get(playerId).monsterSpawningEnabled();
    }

    public boolean allowsNaturalMobSpawn(
            UUID playerId,
            boolean hostileMob
    ) {
        return mobSpawnPolicy.allows(
                get(playerId),
                hostileMob
        );
    }

    public boolean isQuickBuyEnabled(UUID playerId) {
        return get(playerId).quickBuyEnabled();
    }

    public boolean isScoreboardEnabled(UUID playerId) {
        return get(playerId).scoreboardEnabled();
    }

    public boolean isNightVisionEnabled(UUID playerId) {
        return get(playerId).nightVisionEnabled();
    }

    public boolean isSpawnEggAllowed(
            UUID playerId,
            String materialName
    ) {
        return mobSpawnPolicy.allowsSpawnEgg(
                get(playerId),
                materialName
        );
    }

    public boolean isTpAutoEnabled(UUID playerId) {
        return get(playerId).tpAutoEnabled();
    }

    public boolean isReceiveTpaRequestsEnabled(UUID playerId) {
        return get(playerId).receiveTpaRequests();
    }

    public boolean isReceiveTpahereRequestsEnabled(UUID playerId) {
        return get(playerId).receiveTpahereRequests();
    }

    public void unload(UUID playerId) {
        cache.remove(playerId);
    }

    public void clear() {
        cache.clear();
    }
}
