package vn.phuc.pscore.settings;

import java.util.Objects;
import java.util.UUID;

/** Immutable per-player communication preferences. */
public record CommunicationSettings(
        UUID playerId,
        boolean publicChatEnabled,
        boolean privateMessagesEnabled,
        boolean deathAnnouncementsEnabled
) {
    public CommunicationSettings {
        Objects.requireNonNull(playerId, "playerId");
    }

    public static CommunicationSettings defaults(UUID playerId) {
        return new CommunicationSettings(playerId, true, true, true);
    }

    public CommunicationSettings withPublicChatEnabled(boolean enabled) {
        return new CommunicationSettings(
                playerId,
                enabled,
                privateMessagesEnabled,
                deathAnnouncementsEnabled
        );
    }

    public CommunicationSettings withPrivateMessagesEnabled(boolean enabled) {
        return new CommunicationSettings(
                playerId,
                publicChatEnabled,
                enabled,
                deathAnnouncementsEnabled
        );
    }

    public CommunicationSettings withDeathAnnouncementsEnabled(boolean enabled) {
        return new CommunicationSettings(
                playerId,
                publicChatEnabled,
                privateMessagesEnabled,
                enabled
        );
    }
}
