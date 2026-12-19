package vn.phuc.pscore.settings;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Static bridge for chat and death-event consumers. */
public final class CommunicationSettingsAccess {

    private static final AtomicReference<CommunicationSettingsService> ACTIVE =
            new AtomicReference<>();

    private CommunicationSettingsAccess() {
    }

    public static void bind(CommunicationSettingsService service) {
        if (service == null) {
            throw new IllegalArgumentException(
                    "CommunicationSettingsService cannot be null."
            );
        }
        ACTIVE.set(service);
    }

    public static void unbind(CommunicationSettingsService service) {
        if (service != null) {
            ACTIVE.compareAndSet(service, null);
        }
    }

    /** Preloads the currently active cluster before an async chat event can query it. */
    public static void preload(UUID playerId) {
        CommunicationSettingsService service = ACTIVE.get();
        if (service != null && playerId != null) {
            service.get(playerId);
        }
    }

    public static void unload(UUID playerId) {
        CommunicationSettingsService service = ACTIVE.get();
        if (service != null && playerId != null) {
            service.unload(playerId);
        }
    }

    public static boolean isPublicChatEnabledCached(UUID playerId) {
        CommunicationSettingsService service = ACTIVE.get();
        return service == null || service.isPublicChatEnabledCached(playerId);
    }

    public static boolean isPrivateMessagesEnabled(UUID playerId) {
        CommunicationSettingsService service = ACTIVE.get();
        return service == null || service.isPrivateMessagesEnabled(playerId);
    }

    public static boolean isDeathAnnouncementsEnabled(UUID playerId) {
        CommunicationSettingsService service = ACTIVE.get();
        return service == null || service.isDeathAnnouncementsEnabled(playerId);
    }
}
