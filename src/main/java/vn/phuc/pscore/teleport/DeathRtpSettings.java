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

        return new DeathRtpSettings(
                config.getBoolean(
                        "teleport.death-rtp.enabled",
                        true
                ),
                config.getBoolean(
                        "teleport.death-rtp.same-environment",
                        true
                ),
                config.getBoolean(
                        "teleport.death-rtp.only-when-no-bed-or-anchor",
                        false
                )
        );
    }
      }
