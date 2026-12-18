package vn.phuc.pscore.auth;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import vn.phuc.pscore.PSCore;

import java.io.File;
import java.io.IOException;

/** Auth Lobby settings are stored alongside both cluster Spawn definitions. */
public final class AuthLobbySettings {

    private final String worldName;
    private final int spawnX;
    private final int spawnY;
    private final int spawnZ;
    private final int platformRadius;
    private final int timeoutSeconds;

    public AuthLobbySettings(PSCore plugin) {
        FileConfiguration legacy = plugin.getConfig();
        File file = new File(plugin.getDataFolder(), "spawn.yml");
        if (!file.exists()) {
            plugin.saveResource("spawn.yml", false);
        }

        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        boolean changed = false;
        changed |= setDefault(data, "auth.world", legacy.getString("auth-lobby.world", "auth_lobby"));
        changed |= setDefault(data, "auth.x", legacy.getInt("auth-lobby.spawn.x", 0));
        changed |= setDefault(data, "auth.y", legacy.getInt("auth-lobby.spawn.y", 100));
        changed |= setDefault(data, "auth.z", legacy.getInt("auth-lobby.spawn.z", 0));
        changed |= setDefault(data, "auth.platform-radius", legacy.getInt("auth-lobby.platform-radius", 4));
        changed |= setDefault(data, "auth.timeout-seconds", legacy.getInt("auth-lobby.timeout-seconds", 120));

        if (changed) {
            try {
                data.save(file);
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not migrate Auth Lobby coordinates into spawn.yml.",
                        exception
                );
            }
        }

        this.worldName = data.getString("auth.world", "auth_lobby");
        this.spawnX = data.getInt("auth.x", 0);
        this.spawnY = data.getInt("auth.y", 100);
        this.spawnZ = data.getInt("auth.z", 0);
        this.platformRadius = data.getInt("auth.platform-radius", 4);
        this.timeoutSeconds = data.getInt("auth.timeout-seconds", 120);
        validate();
    }

    private boolean setDefault(
            YamlConfiguration data,
            String path,
            Object value
    ) {
        if (data.contains(path)) {
            return false;
        }
        data.set(path, value);
        return true;
    }

    private void validate() {
        if (worldName == null || worldName.isBlank()) {
            throw new IllegalArgumentException("Auth Lobby world name cannot be empty.");
        }
        if (spawnY < 2 || spawnY > 250) {
            throw new IllegalArgumentException("Auth Lobby spawn Y must be between 2 and 250.");
        }
        if (platformRadius < 2 || platformRadius > 16) {
            throw new IllegalArgumentException("Auth Lobby platform radius must be between 2 and 16.");
        }
        if (timeoutSeconds < 10 || timeoutSeconds > 600) {
            throw new IllegalArgumentException("Auth Lobby timeout must be between 10 and 600 seconds.");
        }
    }

    public String getWorldName() { return worldName; }
    public int getSpawnX() { return spawnX; }
    public int getSpawnY() { return spawnY; }
    public int getSpawnZ() { return spawnZ; }
    public int getPlatformRadius() { return platformRadius; }
    public int getTimeoutSeconds() { return timeoutSeconds; }
}
