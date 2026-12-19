package vn.phuc.pscore.settings;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Cluster-scoped communication settings cache, safe for async chat lookups. */
public final class CommunicationSettingsService {

    private final CommunicationSettingsRepository repository;
    private final ConcurrentMap<SettingsKey, CommunicationSettings> cache =
            new ConcurrentHashMap<>();

    public CommunicationSettingsService(CommunicationSettingsRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public CommunicationSettings get(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        SettingsKey key = currentKey(playerId);
        return cache.computeIfAbsent(
                key,
                ignored -> repository.load(key.playerId(), key.clusterId())
                        .orElseGet(() -> CommunicationSettings.defaults(playerId))
        );
    }

    public boolean isPublicChatEnabledCached(UUID playerId) {
        CommunicationSettings settings = cache.get(currentKey(playerId));
        return settings == null || settings.publicChatEnabled();
    }

    public boolean isPrivateMessagesEnabled(UUID playerId) {
        return get(playerId).privateMessagesEnabled();
    }

    public boolean isDeathAnnouncementsEnabled(UUID playerId) {
        return get(playerId).deathAnnouncementsEnabled();
    }

    public boolean togglePublicChat(UUID playerId) {
        CommunicationSettings current = get(playerId);
        return update(playerId, current.withPublicChatEnabled(
                !current.publicChatEnabled())).publicChatEnabled();
    }

    public boolean togglePrivateMessages(UUID playerId) {
        CommunicationSettings current = get(playerId);
        return update(playerId, current.withPrivateMessagesEnabled(
                !current.privateMessagesEnabled())).privateMessagesEnabled();
    }

    public boolean toggleDeathAnnouncements(UUID playerId) {
        CommunicationSettings current = get(playerId);
        return update(playerId, current.withDeathAnnouncementsEnabled(
                !current.deathAnnouncementsEnabled())).deathAnnouncementsEnabled();
    }

    private CommunicationSettings update(
            UUID playerId,
            CommunicationSettings updated
    ) {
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

    public void unload(UUID playerId) {
        cache.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    public void clear() {
        cache.clear();
    }

    private record SettingsKey(UUID playerId, String clusterId) {
    }
}
