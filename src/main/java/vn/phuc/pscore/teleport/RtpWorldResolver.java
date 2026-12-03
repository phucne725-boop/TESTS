package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.World;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class RtpWorldResolver {

    private final PSCore plugin;

    public RtpWorldResolver(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    /**
     * Returns configured RTP worlds that are currently loaded.
     *
     * Default world names:
     * - world
     * - world_nether
     * - world_the_end
     */
    public List<World> resolve() {
        List<World> worlds = new ArrayList<>();

        addWorld(
                worlds,
                "teleport.rtp-worlds.overworld",
                "world",
                World.Environment.NORMAL
        );

        addWorld(
                worlds,
                "teleport.rtp-worlds.nether",
                "world_nether",
                World.Environment.NETHER
        );

        addWorld(
                worlds,
                "teleport.rtp-worlds.end",
                "world_the_end",
                World.Environment.THE_END
        );

        return List.copyOf(worlds);
    }

    private void addWorld(
            List<World> result,
            String configPath,
            String defaultName,
            World.Environment expectedEnvironment
    ) {
        String worldName = plugin.getConfig().getString(
                configPath,
                defaultName
        );

        if (worldName == null || worldName.isBlank()) {
            plugin.getLogger().warning(
                    "RTP world name is empty: " + configPath
            );
            return;
        }

        World world = Bukkit.getWorld(worldName.trim());

        if (world == null) {
            plugin.getLogger().warning(
                    "Configured RTP world is not loaded: " + worldName
            );
            return;
        }

        if (world.getEnvironment() != expectedEnvironment) {
            plugin.getLogger().warning(
                    "RTP world has the wrong environment: "
                            + worldName
            );
            return;
        }

        if (result.stream().noneMatch(
                existing -> existing.getUID().equals(world.getUID())
        )) {
            result.add(world);
        }
    }
}
