package vn.phuc.pscore.settings;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Provides the active player-settings service to connected feature modules.
 */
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

    public static boolean isQuickBuyEnabled(UUID playerId) {
        SettingsService service = ACTIVE.get();

        return service != null
                && service.isQuickBuyEnabled(playerId);
    }

    public static void setQuickBuyEnabled(
            UUID playerId,
            boolean enabled
    ) {
        SettingsService service = ACTIVE.get();

        if (service != null) {
            service.setQuickBuyEnabled(
                    playerId,
                    enabled
            );
        }
    }
}
