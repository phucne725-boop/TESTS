package vn.phuc.pscore.auth;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Objects;

public final class AuthLocationListener implements Listener {

    private final AuthReturnLocationService locationService;

    public AuthLocationListener(
            AuthReturnLocationService locationService
    ) {
        this.locationService = Objects.requireNonNull(locationService);
    }

    /*
     * LOWEST captures the player's previous location before
     * AuthLobbyJoinListener teleports them into the auth world.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        locationService.remember(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        locationService.remember(event.getPlayer());
    }
}
