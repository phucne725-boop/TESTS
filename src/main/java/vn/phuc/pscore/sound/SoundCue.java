package vn.phuc.pscore.sound;

public enum SoundCue {

    GUI_OPEN(
            "gui-open",
            "BLOCK_CHEST_OPEN",
            0.8f,
            1.0f
    ),

    GUI_CLICK(
            "gui-click",
            "UI_BUTTON_CLICK",
            0.7f,
            1.0f
    ),

    SUCCESS(
            "success",
            "ENTITY_PLAYER_LEVELUP",
            0.8f,
            1.0f
    ),

    FAILURE(
            "failure",
            "ENTITY_VILLAGER_NO",
            0.8f,
            1.0f
    ),

    MONEY(
            "money",
            "ENTITY_EXPERIENCE_ORB_PICKUP",
            0.8f,
            1.2f
    ),

    ORDER_DELIVERY(
            "order-delivery",
            "ENTITY_PLAYER_LEVELUP",
            0.9f,
            1.1f
    ),

    AUCTION(
            "auction",
            "BLOCK_NOTE_BLOCK_PLING",
            0.8f,
            1.1f
    ),

    ROLE(
            "role",
            "BLOCK_BEACON_ACTIVATE",
            0.8f,
            1.0f
    ),

    HOME(
            "home",
            "ENTITY_ENDERMAN_TELEPORT",
            0.9f,
            1.0f
    ),

    TELEPORT(
            "teleport",
            "ENTITY_ENDERMAN_TELEPORT",
            0.9f,
            1.0f
    ),

    TELEPORT_REQUEST(
            "teleport-request",
            "BLOCK_NOTE_BLOCK_PLING",
            0.8f,
            1.2f
    ),

    RTP(
            "rtp",
            "ENTITY_ENDERMAN_TELEPORT",
            0.9f,
            0.9f
    ),

    TELEPORT_COUNTDOWN(
            "teleport-countdown",
            "BLOCK_NOTE_BLOCK_HAT",
            0.65f,
            1.25f
    ),

    COMBAT_START(
            "combat-start",
            "ENTITY_EXPERIENCE_ORB_PICKUP",
            0.8f,
            0.7f
    ),

    COMBAT_END(
            "combat-end",
            "BLOCK_NOTE_BLOCK_PLING",
            0.7f,
            1.2f
    );

    private final String configKey;
    private final String defaultSound;
    private final float defaultVolume;
    private final float defaultPitch;

    SoundCue(
            String configKey,
            String defaultSound,
            float defaultVolume,
            float defaultPitch
    ) {
        this.configKey = configKey;
        this.defaultSound = defaultSound;
        this.defaultVolume = defaultVolume;
        this.defaultPitch = defaultPitch;
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getDefaultSound() {
        return defaultSound;
    }

    public float getDefaultVolume() {
        return defaultVolume;
    }

    public float getDefaultPitch() {
        return defaultPitch;
    }
}
