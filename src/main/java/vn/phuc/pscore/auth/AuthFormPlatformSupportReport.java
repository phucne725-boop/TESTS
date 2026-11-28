package vn.phuc.pscore.auth;

import java.time.Instant;
import java.util.Objects;

public record AuthFormPlatformSupportReport(
        AuthFormPlatform platform,
        boolean detected,
        boolean apiAvailable,
        String details,
        Instant checkedAt
) {
    public AuthFormPlatformSupportReport {
        Objects.requireNonNull(platform);
        Objects.requireNonNull(details);
        Objects.requireNonNull(checkedAt);
    }

    public boolean isSupported() {
        return detected && apiAvailable;
    }
}
