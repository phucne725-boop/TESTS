package vn.phuc.pscore.teleport;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.Objects;

public record DeathRtpSettings(
        boolean enabled,
        boolean sameEnvironment,
        boolean onlyWhenNoBedOrAnchor
) {

    public static DeathRtpSettings from(FileConfiguration config) {
        Objects.requireNonNull(config, "config");

        /*
         * Prefer the canonical teleport.* path if it exists.
         * Read the existing kit.* path as fallback so older config.yml
         * values are not silently discarded.
         */
        String canonical = "teleport.death-rtp.";
        String legacy = "kit.death-rtp.";

        return new DeathRtpSettings(
                config.getBoolean(
                        canonical + "enabled",
                        config.getBoolean(legacy + "enabled", true)
                ),
                config.getBoolean(
                        canonical + "same-environment",
                        config.getBoolean(legacy + "same-environment", true)
                ),
                config.getBoolean(
                        canonical + "only-when-no-bed-or-anchor",
                        config.getBoolean(
                                legacy + "only-when-no-bed-or-anchor",
                                false
                        )
                )
        );
    }
}
