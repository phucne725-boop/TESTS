package vn.phuc.pscore.auth;

import java.util.Set;

public record AuthFormPlatformCapabilities(
        AuthFormPlatform platform,
        Set<String> features
) {
    public AuthFormPlatformCapabilities {
        if (platform == null) {
            throw new IllegalArgumentException("Platform is required.");
        }
        features = Set.copyOf(features);
    }

    public boolean supports(String feature) {
        return feature != null && features.contains(feature);
    }

    public static AuthFormPlatformCapabilities javaPaper() {
        return new AuthFormPlatformCapabilities(
                AuthFormPlatform.JAVA,
                Set.of("paper-dialog", "text-input")
        );
    }

    public static AuthFormPlatformCapabilities bedrock() {
        return new AuthFormPlatformCapabilities(
                AuthFormPlatform.BEDROCK,
                Set.of("floodgate", "cumulus", "custom-form", "text-input")
        );
    }

    public static AuthFormPlatformCapabilities unknown() {
        return new AuthFormPlatformCapabilities(
                AuthFormPlatform.UNKNOWN,
                Set.of()
        );
    }
}
