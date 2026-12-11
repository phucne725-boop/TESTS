package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.staff.GhostStateService;

import java.util.Objects;

/** Coordinates Auth Lobby isolation with other PSCore player-visibility states. */
public final class AuthLobbyVisibilityService {

    private static volatile AuthLobbyWorldManager activeWorldManager;

    private final Plugin plugin;
    private final AuthLobbyWorldManager worldManager;

    public AuthLobbyVisibilityService(
            Plugin plugin,
            AuthLobbyWorldManager worldManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.worldManager = Objects.requireNonNull(worldManager, "worldManager");
        activeWorldManager = worldManager;
    }

    /** True when the target must remain hidden from this viewer. */
    public static boolean mustHide(Player viewer, Player target) {
        if (viewer == null || target == null) {
            return true;
        }

        if (GhostStateService.isHiddenGhost(target.getUniqueId())) {
            return true;
        }

        AuthLobbyWorldManager manager = activeWorldManager;
        return manager != null
                && (manager.isAuthLobby(viewer.getWorld())
                || manager.isAuthLobby(target.getWorld()));
    }

    public void refresh() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (viewer.equals(target)) {
                    continue;
                }

                if (mustHide(viewer, target)) {
                    viewer.hidePlayer(plugin, target);
                } else {
                    viewer.showPlayer(plugin, target);
                }
            }
        }
    }

    public void refresh(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }

        refresh();
    }

    public void clearWorldManager() {
        if (activeWorldManager == worldManager) {
            activeWorldManager = null;
        }
    }
}
