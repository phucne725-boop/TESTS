package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.auth.AuthLobbyVisibilityService;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Stores the previous mode and hides Ghost players from every other player. */
public final class GhostStateService implements Listener {

    private static final Set<UUID> HIDDEN_GHOSTS =
            ConcurrentHashMap.newKeySet();

    private final Plugin plugin;
    private final Map<UUID, GameMode> previousModes =
            new ConcurrentHashMap<>();

    public GhostStateService(Plugin plugin) {
        this.plugin = plugin;
    }

    public boolean enter(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }

        UUID playerId = player.getUniqueId();
        if (previousModes.containsKey(playerId)) {
            return false;
        }

        previousModes.put(playerId, player.getGameMode());
        HIDDEN_GHOSTS.add(playerId);

        player.setGameMode(GameMode.SPECTATOR);
        hideFromEveryone(player);
        return true;
    }

    public boolean exit(Player player) {
        if (player == null) {
            return false;
        }

        UUID playerId = player.getUniqueId();
        GameMode previous = previousModes.remove(playerId);
        if (previous == null) {
            return false;
        }

        HIDDEN_GHOSTS.remove(playerId);

        if (player.isOnline()) {
            player.setGameMode(previous);
            showToEveryone(player);
        }

        return true;
    }

    public boolean isGhost(Player player) {
        return player != null
                && previousModes.containsKey(player.getUniqueId());
    }

    public static boolean isHiddenGhost(UUID playerId) {
        return playerId != null && HIDDEN_GHOSTS.contains(playerId);
    }

    private void hideFromEveryone(Player target) {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.equals(target)) {
                viewer.hidePlayer(plugin, target);
            }
        }
    }

    private void showToEveryone(Player target) {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(target)) {
                continue;
            }

            if (AuthLobbyVisibilityService.mustHide(viewer, target)) {
                viewer.hidePlayer(plugin, target);
            } else {
                viewer.showPlayer(plugin, target);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joining = event.getPlayer();

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.equals(joining)) {
                continue;
            }

            if (isGhost(online)) {
                joining.hidePlayer(plugin, online);
            }

            if (isGhost(joining)) {
                online.hidePlayer(plugin, joining);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player quitting = event.getPlayer();

        if (OwnerIdentityService.isOwner(quitting.getUniqueId())) {
            // Staff Mode is session-only; leaving as Owner ends every Ghost session.
            restoreAll();
            return;
        }

        previousModes.remove(quitting.getUniqueId());
        HIDDEN_GHOSTS.remove(quitting.getUniqueId());
    }

    public void restoreAll() {
        ArrayList<UUID> playerIds = new ArrayList<>(previousModes.keySet());

        for (UUID playerId : playerIds) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                exit(player);
            } else {
                previousModes.remove(playerId);
                HIDDEN_GHOSTS.remove(playerId);
            }
        }

        previousModes.clear();
        HIDDEN_GHOSTS.removeAll(playerIds);
    }
}
