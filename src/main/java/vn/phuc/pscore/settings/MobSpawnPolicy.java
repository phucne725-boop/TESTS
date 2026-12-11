package vn.phuc.pscore.settings;

import java.util.Objects;

public final class MobSpawnPolicy {

    public boolean allows(
            PlayerSettings settings,
            boolean hostileMob
    ) {
        Objects.requireNonNull(settings, "settings");

        return settings.mobSpawningEnabled()
                && (!hostileMob || settings.monsterSpawningEnabled());
    }

    public boolean allowsSpawnEgg(
            PlayerSettings settings,
            String materialName
    ) {
        Objects.requireNonNull(settings, "settings");
        return settings.isSpawnEggAllowed(materialName);
    }
}
