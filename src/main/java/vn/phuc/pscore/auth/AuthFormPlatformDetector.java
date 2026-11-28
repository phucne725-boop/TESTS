
package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

public final class AuthFormPlatformDetector {

    private static final String FLOODGATE_API =
            "org.geysermc.floodgate.api.FloodgateApi";

    public AuthFormPlatform detect(Player player) {
        if (player == null || !player.isOnline()) {
            return AuthFormPlatform.UNKNOWN;
        }

        if (!Bukkit.getPluginManager().isPluginEnabled("floodgate")) {
            return AuthFormPlatform.JAVA;
        }

        try {
            Class<?> apiClass = Class.forName(FLOODGATE_API);

            Method getInstance = apiClass.getMethod("getInstance");
            Object api = getInstance.invoke(null);

            Method isFloodgatePlayer = apiClass.getMethod(
                    "isFloodgatePlayer",
                    UUID.class
            );

            Object result = isFloodgatePlayer.invoke(
                    api,
                    player.getUniqueId()
            );

            if (result instanceof Boolean bedrock && bedrock) {
                return AuthFormPlatform.BEDROCK;
            }

            return AuthFormPlatform.JAVA;

        } catch (ReflectiveOperationException
                 | LinkageError exception) {
            return AuthFormPlatform.UNKNOWN;
        }
    }

    public boolean isFloodgateInstalled() {
        Plugin plugin = Bukkit.getPluginManager()
                .getPlugin("floodgate");

        return plugin != null && plugin.isEnabled();
    }
}
