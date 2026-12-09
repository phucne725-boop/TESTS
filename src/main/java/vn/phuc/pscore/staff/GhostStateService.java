package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the pre-Ghost game mode so players can always return safely. */
public final class GhostStateService implements Listener {

    private final Map<UUID, GameMode> previousModes = new ConcurrentHashMap<>();

    public boolean enter(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        UUID playerId = player.getUniqueId();
        if (previousModes.containsKey(playerId)) {
            return false;
        }

        previousModes.put(playerId, player.getGameMode());
        player.setGameMode(GameMode.SPECTATOR);
        return true;
    }

    public boolean exit(Player player) {
        if (player == null) {
            return false;
        }
        GameMode previous = previousModes.remove(player.getUniqueId());
        if (previous == null) {
            return false;
        }
        if (player.isOnline()) {
            player.setGameMode(previous);
        }
        return true;
    }

    public boolean isGhost(Player player) {
        return player != null && previousModes.containsKey(player.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        exit(event.getPlayer());
    }

    public void restoreAll() {
        for (UUID playerId : previousModes.keySet()) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                exit(player);
            } else {
                previousModes.remove(playerId);
            }
        }
        previousModes.clear();
    }
}
