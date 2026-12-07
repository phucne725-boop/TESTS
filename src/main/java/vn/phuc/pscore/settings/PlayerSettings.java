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
        Set<String> disabledSpawnEggs,
        boolean tpAutoEnabled,
        boolean receiveTpaRequests,
        boolean receiveTpahereRequests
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

    /**
     * Backwards-compatible constructor for callers using the original
     * settings shape.
     */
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
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests
        );
    }

    public PlayerSettings withQuickBuyEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                enabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests
        );
    }

    public PlayerSettings withScoreboardEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                quickBuyEnabled,
                enabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests
        );
    }

    public PlayerSettings withNightVisionEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                enabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests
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
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                updated,
                tpAutoEnabled,
                receiveTpaRequests,
                receiveTpahereRequests
        );
    }

    public PlayerSettings withTpAutoEnabled(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                enabled,
                receiveTpaRequests,
                receiveTpahereRequests
        );
    }

    public PlayerSettings withReceiveTpaRequests(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                enabled,
                receiveTpahereRequests
        );
    }

    public PlayerSettings withReceiveTpahereRequests(boolean enabled) {
        return copy(
                mobSpawningEnabled,
                quickBuyEnabled,
                scoreboardEnabled,
                nightVisionEnabled,
                disabledSpawnEggs,
                tpAutoEnabled,
                receiveTpaRequests,
                enabled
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
            boolean newQuickBuyEnabled,
            boolean newScoreboardEnabled,
            boolean newNightVisionEnabled,
            Set<String> newDisabledSpawnEggs,
            boolean newTpAutoEnabled,
            boolean newReceiveTpaRequests,
            boolean newReceiveTpahereRequests
    ) {
        return new PlayerSettings(
                playerId,
                newMobSpawningEnabled,
                newQuickBuyEnabled,
                newScoreboardEnabled,
                newNightVisionEnabled,
                newDisabledSpawnEggs,
                newTpAutoEnabled,
                newReceiveTpaRequests,
                newReceiveTpahereRequests
        );
    }
            }
