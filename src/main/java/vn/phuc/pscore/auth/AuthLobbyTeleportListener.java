package vn.phuc.pscore.auth;

import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/** Prevents unauthenticated players from teleporting out of Auth Lobby. */
public final class AuthLobbyTeleportListener implements Listener {

    private final AuthLobbyWorldManager worldManager;
    private final Predicate<UUID> authenticated;

    public AuthLobbyTeleportListener(
            AuthLobbyWorldManager worldManager,
            Predicate<UUID> authenticated
    ) {
        this.worldManager = Objects.requireNonNull(worldManager);
        this.authenticated = Objects.requireNonNull(authenticated);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (authenticated.test(event.getPlayer().getUniqueId())
                || !worldManager.isAuthLobby(event.getPlayer().getWorld())) {
            return;
        }
        Location destination = event.getTo();
        if (destination == null || !worldManager.isAuthLobby(destination.getWorld())) {
            event.setCancelled(true);
        }
    }
}
