package vn.phuc.pscore.settings;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Cross-module Pay preference access. */
public final class PaySettingsAccess {

    private static final AtomicReference<PaySettingsRepository> ACTIVE =
            new AtomicReference<>();

    private PaySettingsAccess() {
    }

    public static void bind(PaySettingsRepository repository) {
        if (repository == null) {
            throw new IllegalArgumentException(
                    "PaySettingsRepository cannot be null."
            );
        }

        ACTIVE.set(repository);
    }

    public static void unbind(PaySettingsRepository repository) {
        if (repository != null) {
            ACTIVE.compareAndSet(repository, null);
        }
    }

    public static boolean canSend(UUID playerId) {
        PaySettingsRepository repository = ACTIVE.get();

        return repository == null
                || repository.get(playerId).allowSending();
    }

    public static boolean canReceive(UUID playerId) {
        PaySettingsRepository repository = ACTIVE.get();

        return repository == null
                || repository.get(playerId).allowReceiving();
    }

    public static boolean toggleSending(UUID playerId) {
        PaySettingsRepository repository = requireRepository();

        boolean enabled = !repository.get(playerId).allowSending();

        repository.setAllowSending(playerId, enabled);

        return enabled;
    }

    public static boolean toggleReceiving(UUID playerId) {
        PaySettingsRepository repository = requireRepository();

        boolean enabled = !repository.get(playerId).allowReceiving();

        repository.setAllowReceiving(playerId, enabled);

        return enabled;
    }

    private static PaySettingsRepository requireRepository() {
        PaySettingsRepository repository = ACTIVE.get();

        if (repository == null) {
            throw new IllegalStateException(
                    "Pay settings are not available."
            );
        }

        return repository;
    }
}
