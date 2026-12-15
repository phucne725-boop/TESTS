package vn.phuc.pscore.settings;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Shared, startup-safe access to the Duel invitation preference service. */
public final class DuelInvitePreferenceAccess {

    private static final AtomicReference<DuelInvitePreferenceService> ACTIVE =
            new AtomicReference<>();

    private DuelInvitePreferenceAccess() {
    }

    public static void bind(DuelInvitePreferenceService service) {
        if (service == null) {
            throw new IllegalArgumentException("Duel preference service cannot be null.");
        }
        ACTIVE.set(service);
    }

    public static void unbind(DuelInvitePreferenceService service) {
        if (service != null) {
            ACTIVE.compareAndSet(service, null);
        }
    }

    /** Keep invites enabled until Settings has initialized during startup. */
    public static boolean isEnabled(UUID playerId) {
        DuelInvitePreferenceService service = ACTIVE.get();
        return service == null || service.isEnabled(playerId);
    }
}
