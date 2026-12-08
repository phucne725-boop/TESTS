package vn.phuc.pscore.settings;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Keeps chat recipient checks memory-only, including during async chat events. */
public final class CommunicationSettingsService {

    private final CommunicationSettingsRepository repository;

    private final ConcurrentMap<UUID, CommunicationSettings> cache =
            new ConcurrentHashMap<>();

    public CommunicationSettingsService(
            CommunicationSettingsRepository repository
    ) {
        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );
    }

    public CommunicationSettings get(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        return cache.computeIfAbsent(
                playerId,
                id -> repository.load(id)
                        .orElseGet(() -> CommunicationSettings.defaults(id))
        );
    }

    public boolean isPublicChatEnabledCached(UUID playerId) {
        CommunicationSettings settings = cache.get(playerId);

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

        return update(
                current.withPublicChatEnabled(
                        !current.publicChatEnabled()
                )
        ).publicChatEnabled();
    }

    public boolean togglePrivateMessages(UUID playerId) {
        CommunicationSettings current = get(playerId);

        return update(
                current.withPrivateMessagesEnabled(
                        !current.privateMessagesEnabled()
                )
        ).privateMessagesEnabled();
    }

    public boolean toggleDeathAnnouncements(UUID playerId) {
        CommunicationSettings current = get(playerId);

        return update(
                current.withDeathAnnouncementsEnabled(
                        !current.deathAnnouncementsEnabled()
                )
        ).deathAnnouncementsEnabled();
    }

    private CommunicationSettings update(
            CommunicationSettings updated
    ) {
        repository.save(updated);
        cache.put(updated.playerId(), updated);
        return updated;
    }

    public void unload(UUID playerId) {
        cache.remove(playerId);
    }

    public void clear() {
        cache.clear();
    }
}
