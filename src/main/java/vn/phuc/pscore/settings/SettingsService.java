package vn.phuc.pscore.settings;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** In-memory settings cache is partitioned by player and active cluster. */
public final class SettingsService {

    private final PlayerSettingsRepository repository;
    private final MobSpawnPolicy mobSpawnPolicy = new MobSpawnPolicy();
    private final Map<SettingsKey, PlayerSettings> cache = new HashMap<>();

    public SettingsService(PlayerSettingsRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public PlayerSettings get(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        SettingsKey key = currentKey(playerId);
        return cache.computeIfAbsent(
                key,
                ignored -> repository.load(key.playerId(), key.clusterId())
                        .orElseGet(() -> PlayerSettings.defaults(playerId))
        );
    }

    private PlayerSettings update(UUID playerId, PlayerSettings updated) {
        if (!playerId.equals(updated.playerId())) {
            throw new IllegalArgumentException("Settings belong to another player.");
        }
        SettingsKey key = currentKey(playerId);
        repository.save(updated, key.clusterId());
        cache.put(key, updated);
        return updated;
    }

    private SettingsKey currentKey(UUID playerId) {
        return new SettingsKey(
                playerId,
                ClusterContextAccess.clusterKey(playerId)
        );
    }

    public boolean toggleMobSpawning(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean enabled = !current.mobSpawningEnabled();
        update(playerId, current.withMobSpawningEnabled(enabled));
        return enabled;
    }

    public boolean toggleMonsterSpawning(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean enabled = !current.monsterSpawningEnabled();
        update(playerId, current.withMonsterSpawningEnabled(enabled));
        return enabled;
    }

    public boolean toggleQuickBuy(UUID playerId) {
        return setQuickBuyEnabled(playerId, !get(playerId).quickBuyEnabled());
    }

    public boolean setQuickBuyEnabled(UUID playerId, boolean enabled) {
        update(playerId, get(playerId).withQuickBuyEnabled(enabled));
        return enabled;
    }

    public boolean toggleScoreboard(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean enabled = !current.scoreboardEnabled();
        update(playerId, current.withScoreboardEnabled(enabled));
        return enabled;
    }

    public boolean setNightVision(UUID playerId, boolean enabled) {
        update(playerId, get(playerId).withNightVisionEnabled(enabled));
        return enabled;
    }

    public boolean toggleSpawnEgg(UUID playerId, String materialName) {
        PlayerSettings current = get(playerId);
        boolean disabled = !current.isSpawnEggDisabled(materialName);
        update(playerId, current.withSpawnEggDisabled(materialName, disabled));
        return !disabled;
    }

    public boolean toggleTpAutoEnabled(UUID playerId) {
        PlayerSettings current = get(playerId);
        return setTpAutoEnabled(playerId, !current.tpAutoEnabled());
    }

    public boolean setTpAutoEnabled(UUID playerId, boolean enabled) {
        update(playerId, get(playerId).withTpAutoEnabled(enabled));
        return enabled;
    }

    public boolean toggleReceiveTpaRequests(UUID playerId) {
        return setReceiveTpaRequests(playerId, !get(playerId).receiveTpaRequests());
    }

    public boolean setReceiveTpaRequests(UUID playerId, boolean enabled) {
        update(playerId, get(playerId).withReceiveTpaRequests(enabled));
        return enabled;
    }

    public boolean toggleReceiveTpahereRequests(UUID playerId) {
        return setReceiveTpahereRequests(playerId, !get(playerId).receiveTpahereRequests());
    }

    public boolean setReceiveTpahereRequests(UUID playerId, boolean enabled) {
        update(playerId, get(playerId).withReceiveTpahereRequests(enabled));
        return enabled;
    }

    public boolean toggleTeamTagVisible(UUID playerId) {
        PlayerSettings current = get(playerId);
        boolean visible = !current.teamTagVisible();
        update(playerId, current.withTeamTagVisible(visible));
        return visible;
    }

    public boolean isTeamTagVisible(UUID playerId) {
        return get(playerId).teamTagVisible();
    }

    public boolean isTeamTagVisible(UUID playerId, String clusterId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(clusterId, "clusterId");
        return repository.load(playerId, clusterId)
                .map(PlayerSettings::teamTagVisible)
                .orElse(true);
    }

    public boolean isMobSpawningEnabled(UUID playerId) {
        return get(playerId).mobSpawningEnabled();
    }

    public boolean isMonsterSpawningEnabled(UUID playerId) {
        return get(playerId).monsterSpawningEnabled();
    }

    public boolean allowsNaturalMobSpawn(UUID playerId, boolean hostileMob) {
        return mobSpawnPolicy.allows(get(playerId), hostileMob);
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

    public boolean isSpawnEggAllowed(UUID playerId, String materialName) {
        return mobSpawnPolicy.allowsSpawnEgg(get(playerId), materialName);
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
        cache.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    public void clear() {
        cache.clear();
    }

    private record SettingsKey(UUID playerId, String clusterId) {
    }
}
