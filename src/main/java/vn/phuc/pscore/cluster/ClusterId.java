package vn.phuc.pscore.cluster;

import java.util.Locale;

/** The two isolated player clusters hosted by PSCore. */
public enum ClusterId {
    ECO("eco", "ECO", "PS-Eco"),
    SURVIVAL("survival", "SURVIVAL", "PS-Survival");

    private final String key;
    private final String displayName;
    private final String serverName;

    ClusterId(String key, String displayName, String serverName) {
        this.key = key;
        this.displayName = displayName;
        this.serverName = serverName;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public String serverName() {
        return serverName;
    }

    public static ClusterId fromKey(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (ClusterId cluster : values()) {
            if (cluster.key.equals(normalized)
                    || cluster.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return cluster;
            }
        }
        if (normalized.equals("chill")) {
            return SURVIVAL;
        }
        return null;
    }
}
