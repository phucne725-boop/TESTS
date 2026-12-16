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

/** Opens the Chat/Menu choice after Auth Lobby has marked the player pending. */
public final class AuthFormJoinListener implements Listener {

    private static final long INITIAL_DELAY_TICKS = 3L;
    private static final long RETRY_DELAY_TICKS = 20L;

    private final Plugin plugin;
    private final AuthService authService;
    private final AuthLobbyStateManager stateManager;
    private final AuthMethodSelectionListener selectionListener;

    public AuthFormJoinListener(
            Plugin plugin,
            AuthService authService,
            AuthLobbyStateManager stateManager,
            AuthMethodSelectionListener selectionListener
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.authService = Objects.requireNonNull(authService);
        this.stateManager = Objects.requireNonNull(stateManager);
        this.selectionListener = Objects.requireNonNull(selectionListener);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> attemptOpen(player), INITIAL_DELAY_TICKS);
    }

    private void attemptOpen(Player player) {
        if (!plugin.isEnabled() || player == null || !player.isOnline()) {
            return;
        }
        UUID playerId = player.getUniqueId();
        if (authService.isAuthenticated(playerId) || !stateManager.isPending(playerId)) {
            return;
        }
        if (selectionListener.openSelection(player)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> attemptOpen(player), RETRY_DELAY_TICKS);
    }
}
