package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.util.Objects;

public final class AuthFormJoinListener implements Listener {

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
                () -> openForm(player),
                2L
        );
    }

    private void openForm(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }

        if (authService.isAuthenticated(player.getUniqueId())) {
            return;
        }

        if (!stateManager.isPending(player.getUniqueId())) {
            return;
        }

        boolean opened = formCoordinator.openInitialForm(player);

        if (!opened) {
            player.sendMessage(
                    "§cKhông thể mở giao diện xác thực. "
                            + "Vui lòng báo quản trị viên."
            );
        }
    }
}
