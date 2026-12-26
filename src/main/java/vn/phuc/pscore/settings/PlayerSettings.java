package vn.phuc.pscore.settings;

import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable personal settings stored for one player. */
public record PlayerSettings(
        UUID playerId,
        boolean mobSpawningEnabled,
        boolean monsterSpawningEnabled,
        boolean quickBuyEnabled,
        boolean scoreboardEnabled,
        boolean nightVisionEnabled,
        Set<String> disabledSpawnEggs,
        boolean tpAutoEnabled,
        boolean receiveTpaRequests,
        boolean receiveTpahereRequests,
        boolean teamTagVisible
) {

    public PlayerSettings {
        Objects.requireNonNull(playerId, "playerId");

        Set<String> normalized = new HashSet<>();
        if (disabledSpawnEggs != null) {
            for (String material : disabledSpawnEggs) {
                if (material == null || material.isBlank()) {
                    continue;
                }

                String name = material.trim().toUpperCase(Locale.ROOT);
                if (name.endsWith("_SPAWN_EGG")) {
                    normalized.add(name);
                }
            }
        }

        disabledSpawnEggs = Set.copyOf(normalized);
    }

    /** Compatibility constructor for the settings shape before Team Tag visibility. */
    public PlayerSettings(
            UUID playerId,
            boolean mobSpawningEnabled,
            boolean monsterSpawningEnabled,
            boolean quickBuyEnabled,
            boolean scoreboardEnabled,
            boolean nightVisionEnabled,
            Set<String> disabledSpawnEggs,
            boolean tpAutoEnabled,
            boolean receiveTpaRequests,
            boolean receiveTpahereRequests
    ) {
        this(
                playerId, mobSpawningEnabled, monsterSpawningEnabled,
                quickBuyEnabled, scoreboardEnabled, nightVisionEnabled,
                disabledSpawnEggs, tpAutoEnabled, receiveTpaRequests,
                receiveTpahereRequests, true
        );
    }

    /** Compatibility constructor for the settings shape used before V15. */
    public PlayerSettings(
            UUID playerId,
            boolean mobSpawningEnabled,
            boolean quickBuyEnabled,
            boolean scoreboardEnabled,
            boolean nightVisionEnabled,
            Set<String> disabledSpawnEggs,
            boolean tpAutoEnabled,
            boolean receiveTpaRequests,
            boolean receiveTpahereRequests
    ) {
        this(
                playerId,
                mobSpawningEnabled,
                true,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                true
        );
    }

    /** Compatibility constructor for callers using the original settings shape. */
    public PlayerSettings(
            UUID playerId,
            boolean mobSpawningEnabled,
            boolean quickBuyEnabled,
            boolean scoreboardEnabled,
            boolean nightVisionEnabled,
            Set<String> disabledSpawnEggs
    ) {
        this(
                playerId,
                mobSpawningEnabled,
                true,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                false,
                true,
                true
        );
    }

    public static PlayerSettings defaults(UUID playerId) {
        return new PlayerSettings(
                playerId,
                true,
                true,
                false,
                true,
                false,
                Set.of(),
                false,
                true,
                true
        );
    }

    public PlayerSettings withMobSpawningEnabled(boolean enabled) {
        return copy(
                enabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withMonsterSpawningEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                enabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withQuickBuyEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                enabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withScoreboardEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                enabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withNightVisionEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                enabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withSpawnEggDisabled(
            String materialName,
            boolean disabled
    ) {
        Objects.requireNonNull(materialName, "materialName");

        String normalized = materialName.trim().toUpperCase(Locale.ROOT);
        if (!normalized.endsWith("_SPAWN_EGG")) {
            throw new IllegalArgumentException(
                    "Material is not a spawn egg: " + materialName
            );
        }

        Set<String> updated = new HashSet<>(disabledSpawnEggs);
        if (disabled) {
            updated.add(normalized);
        } else {
            updated.remove(normalized);
        }

        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                updated,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withTpAutoEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                enabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withReceiveTpaRequests(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                enabled,
                receiveTpahereRequests,
                teamTagVisible
        );
    }

    public PlayerSettings withReceiveTpahereRequests(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                enabled,
                teamTagVisible
        );
    }

    public PlayerSettings withTeamTagVisible(boolean visible) {
        return copy(
                mobSpawningEnabled,
                monsterSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests,
                visible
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

    public boolean isSpawnEggAllowed(String materialName) {
        return !isSpawnEggDisabled(materialName);
    }

    private PlayerSettings copy(
            boolean newMobSpawningEnabled,
            boolean newMonsterSpawningEnabled,
            boolean newQuickBuyEnabled,
            boolean newScoreboardEnabled,
            boolean newNightVisionEnabled,
            Set<String> newDisabledSpawnEggs,
            boolean newTpAutoEnabled,
            boolean newReceiveTpaRequests,
            boolean newReceiveTpahereRequests,
            boolean newTeamTagVisible
    ) {
        return new PlayerSettings(
                playerId,
                newMobSpawningEnabled,
                newMonsterSpawningEnabled,
                newQuickBuyEnabled,
                newScoreboardEnabled,
                newNightVisionEnabled,
                newDisabledSpawnEggs,
                newTpAutoEnabled,
                newReceiveTpaRequests,
                newReceiveTpahereRequests,
                newTeamTagVisible
        );
    }
}
