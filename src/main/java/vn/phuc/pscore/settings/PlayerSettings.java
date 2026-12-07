package vn.phuc.pscore.settings;

import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record PlayerSettings(
        UUID playerId,
        boolean mobSpawningEnabled,
        boolean quickBuyEnabled,
        boolean scoreboardEnabled,
        boolean nightVisionEnabled,
        Set<String> disabledSpawnEggs
) {

    public PlayerSettings {
        Objects.requireNonNull(
                playerId,
                "playerId"
        );

        Set<String> normalized = new HashSet<>();

        if (disabledSpawnEggs != null) {
            for (String material : disabledSpawnEggs) {
                if (material == null || material.isBlank()) {
                    continue;
                }

                String name = material.trim()
                        .toUpperCase(Locale.ROOT);

                if (name.endsWith("_SPAWN_EGG")) {
                    normalized.add(name);
                }
            }
        }

        disabledSpawnEggs = Set.copyOf(normalized);
    }

    public static PlayerSettings defaults(UUID playerId) {
        return new PlayerSettings(
                playerId,
                true,
                false,
                true,
                false,
                Set.of()
        );
    }

    public PlayerSettings withMobSpawningEnabled(
            boolean enabled
    ) {
        return new PlayerSettings(
                playerId,
                enabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs
        );
    }

    public PlayerSettings withQuickBuyEnabled(
            boolean enabled
    ) {
        return new PlayerSettings(
                playerId,
                mobSpawningEnabled,
                enabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs
        );
    }

    public PlayerSettings withScoreboardEnabled(
            boolean enabled
    ) {
        return new PlayerSettings(
                playerId,
                mobSpawningEnabled,
                quickBuyEnabled,
                enabled,
                nightVisionEnabled,
                disabledSpawnEggs
        );
    }

    public PlayerSettings withNightVisionEnabled(
            boolean enabled
    ) {
        return new PlayerSettings(
                playerId,
                mobSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                enabled,
                disabledSpawnEggs
        );
    }

    public PlayerSettings withSpawnEggDisabled(
            String materialName,
            boolean disabled
    ) {
        Objects.requireNonNull(
                materialName,
                "materialName"
        );

        String normalized = materialName.trim()
                .toUpperCase(Locale.ROOT);

        if (!normalized.endsWith("_SPAWN_EGG")) {
            throw new IllegalArgumentException(
                    "Material is not a spawn egg: "
                            + materialName
            );
        }

        Set<String> updated =
                new HashSet<>(disabledSpawnEggs);

        if (disabled) {
            updated.add(normalized);
        } else {
            updated.remove(normalized);
        }

        return new PlayerSettings(
                playerId,
                mobSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                updated
        );
    }

    public boolean isSpawnEggDisabled(String materialName) {
        if (materialName == null) {
            return false;
        }

        return disabledSpawnEggs.contains(
                materialName.trim().toUpperCase(Locale.ROOT)
        );
    }

    /**
     * Checks the player's per-egg rule only. The area-wide mob-spawn
     * permission is checked separately by MobSpawnSettingsListener.
     */
    public boolean isSpawnEggAllowed(String materialName) {
        return !isSpawnEggDisabled(materialName);
    }
}
