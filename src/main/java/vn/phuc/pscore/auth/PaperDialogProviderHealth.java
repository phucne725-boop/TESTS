package vn.phuc.pscore.auth;

import java.util.Objects;

public record PaperDialogProviderHealth(
        boolean apiAvailable,
        boolean providerRegistered,
        int activeForms,
        String message
) {

    public PaperDialogProviderHealth {
        if (activeForms < 0) {
            throw new IllegalArgumentException(
                    "Active form count cannot be negative."
            );
        }

        Objects.requireNonNull(message);
    }

    public boolean isHealthy() {
        return apiAvailable && providerRegistered;
    }

    public static PaperDialogProviderHealth inspect(
            PaperDialogApiProbe probe,
            PaperDialogFormProvider provider
    ) {
        Objects.requireNonNull(probe);

        boolean apiAvailable = probe.isAvailable();
        boolean registered = provider != null
                && provider.isAvailable();

        int activeForms = provider == null
                ? 0
                : provider.getActiveFormCount();

        String message;

        if (!apiAvailable) {
            message = "Paper Dialog API unavailable.";
        } else if (!registered) {
            message = "Paper Dialog provider is not registered.";
        } else {
            message = "Paper Dialog provider ready.";
        }

        return new PaperDialogProviderHealth(
                apiAvailable,
                registered,
                activeForms,
                message
        );
    }
}
