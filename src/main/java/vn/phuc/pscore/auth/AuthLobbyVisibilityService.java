package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.staff.GhostStateService;

import java.util.Objects;

/** Keeps authenticated and unauthenticated players in separate visibility groups. */
public final class AuthLobbyVisibilityService {

    private static volatile AuthLobbyWorldManager activeWorldManager;
    private static volatile AuthLobbyStateManager activeStateManager;

    private final Plugin plugin;
    private final AuthLobbyWorldManager worldManager;
    private final AuthLobbyStateManager stateManager;

    public AuthLobbyVisibilityService(
            Plugin plugin,
            AuthLobbyWorldManager worldManager,
            AuthLobbyStateManager stateManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.worldManager = Objects.requireNonNull(worldManager, "worldManager");
        this.stateManager = Objects.requireNonNull(stateManager, "stateManager");
        activeWorldManager = worldManager;
        activeStateManager = stateManager;
    }

    public static boolean mustHide(Player viewer, Player target) {
        if (viewer == null || target == null) {
            return true;
        }
        if (GhostStateService.isHiddenGhost(target.getUniqueId())) {
            return true;
        }
        AuthLobbyStateManager states = activeStateManager;
        if (states == null) {
            return false;
        }
        return states.isPending(viewer.getUniqueId())
                != states.isPending(target.getUniqueId());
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
        if (player != null && player.isOnline()) {
            refresh();
        }
    }

    public void clearWorldManager() {
        if (activeWorldManager == worldManager) {
            activeWorldManager = null;
        }
        if (activeStateManager == stateManager) {
            activeStateManager = null;
        }
    }
}
