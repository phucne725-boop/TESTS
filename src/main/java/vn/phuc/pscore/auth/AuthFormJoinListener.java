
package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.UUID;

public final class AuthFormJoinListener implements Listener {

    private static final long INITIAL_DELAY_TICKS = 2L;
    private static final long RETRY_DELAY_TICKS = 20L;

    private final Plugin plugin;
    private final AuthService authService;
    private final AuthLobbyStateManager stateManager;
    private final AuthFormCoordinator formCoordinator;

    public AuthFormJoinListener(
            Plugin plugin,
            AuthService authService,
            AuthLobbyStateManager stateManager,
            AuthFormCoordinator formCoordinator
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.authService = Objects.requireNonNull(authService);
        this.stateManager = Objects.requireNonNull(stateManager);
        this.formCoordinator = Objects.requireNonNull(formCoordinator);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTaskLater(
                plugin,
                () -> attemptOpenForm(player),
                INITIAL_DELAY_TICKS
        );
    }

    private void attemptOpenForm(Player player) {
        if (!plugin.isEnabled()
                || player == null
                || !player.isOnline()) {
            return;
        }

        UUID playerId = player.getUniqueId();

        if (authService.isAuthenticated(playerId)) {
            return;
        }

        if (!stateManager.isPending(playerId)) {
            return;
        }

        boolean opened = formCoordinator.openInitialForm(player);

        if (opened) {
            return;
        }

        // Keep retrying until the player is authenticated or leaves.
        Bukkit.getScheduler().runTaskLater(
                plugin,
                () -> attemptOpenForm(player),
                RETRY_DELAY_TICKS
        );
    }
}
