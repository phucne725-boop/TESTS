package vn.phuc.pscore.settings;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Shared access to player settings for feature modules that load independently. */
public final class SettingsAccess {

    private static final AtomicReference<SettingsService> ACTIVE =
            new AtomicReference<>();

    private SettingsAccess() {
    }

    public static void bind(SettingsService service) {
        if (service == null) {
            throw new IllegalArgumentException(
                    "SettingsService cannot be null."
            );
        }
        ACTIVE.set(service);
    }

    public static void unbind(SettingsService service) {
        if (service != null) {
            ACTIVE.compareAndSet(service, null);
        }
    }

    public static void unload(UUID playerId) {
        SettingsService service = ACTIVE.get();
        if (service != null && playerId != null) {
            service.unload(playerId);
        }
    }

    public static boolean isTeamTagVisible(UUID playerId) {
        SettingsService service = ACTIVE.get();
        return service == null || service.isTeamTagVisible(playerId);
    }

    public static boolean isTeamTagVisible(UUID playerId, String clusterId) {
        SettingsService service = ACTIVE.get();
        return service == null || service.isTeamTagVisible(playerId, clusterId);
    }

    public static boolean isQuickBuyEnabled(UUID playerId) {
        SettingsService service = ACTIVE.get();
        return service != null && service.isQuickBuyEnabled(playerId);
    }

    public static void setQuickBuyEnabled(UUID playerId, boolean enabled) {
        SettingsService service = ACTIVE.get();
        if (service != null) {
            service.setQuickBuyEnabled(playerId, enabled);
        }
    }

    public static boolean isTpAutoEnabled(UUID playerId) {
        SettingsService service = ACTIVE.get();
        return service != null && service.isTpAutoEnabled(playerId);
    }

    public static boolean toggleTpAutoEnabled(UUID playerId) {
        SettingsService service = ACTIVE.get();
        if (service == null) {
            throw new IllegalStateException(
                    "Player settings are not available yet."
            );
        }
        return service.toggleTpAutoEnabled(playerId);
    }

    public static boolean isReceiveTpaRequestsEnabled(UUID playerId) {
        SettingsService service = ACTIVE.get();
        // Keep invitations enabled if the settings module is not yet bound.
        return service == null || service.isReceiveTpaRequestsEnabled(playerId);
    }

    public static boolean isReceiveTpahereRequestsEnabled(UUID playerId) {
        SettingsService service = ACTIVE.get();
        // Keep invitations enabled if the settings module is not yet bound.
        return service == null
                || service.isReceiveTpahereRequestsEnabled(playerId);
    }
}
