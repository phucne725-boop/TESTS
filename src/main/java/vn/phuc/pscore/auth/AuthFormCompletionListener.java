package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.UUID;

public final class AuthFormCompletionListener implements Listener {

    private final Plugin plugin;
    private final AuthService authService;
    private final AuthLobbyStateManager stateManager;
    private final AuthLobbyTimeoutManager timeoutManager;
    private final AuthLobbyVisibilityService visibilityService;
    private final AuthReturnLocationService locationService;
    private final AuthFormCoordinator formCoordinator;

    public AuthFormCompletionListener(
            Plugin plugin,
            AuthService authService,
            AuthLobbyStateManager stateManager,
            AuthLobbyTimeoutManager timeoutManager,
            AuthLobbyVisibilityService visibilityService,
            AuthReturnLocationService locationService,
            AuthFormCoordinator formCoordinator
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.authService = Objects.requireNonNull(authService);
        this.stateManager = Objects.requireNonNull(stateManager);
        this.timeoutManager = Objects.requireNonNull(timeoutManager);
        this.visibilityService = Objects.requireNonNull(visibilityService);
        this.locationService = Objects.requireNonNull(locationService);
        this.formCoordinator = Objects.requireNonNull(formCoordinator);
    }

    @EventHandler
    public void onFormCompleted(AuthFormCompletedEvent event) {
        AuthFormType type = event.getFormType();

        if (type == AuthFormType.CHANGE_PASSWORD) {
            return;
        }

        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        if (!event.isSuccessful()) {
            retryForm(player, playerId);
            return;
        }

        if (!authService.isAuthenticated(playerId)) {
            return;
        }

        stateManager.markAuthenticated(playerId);
        timeoutManager.cancel(playerId);

        Bukkit.getScheduler().runTask(
                plugin,
                () -> {
                    if (!player.isOnline()) {
                        return;
                    }

                    boolean restored = locationService.restore(player);

                    if (!restored) {
                        player.sendMessage(
                                "§cKhông tìm được vị trí trở về. "
                                        + "Bạn vẫn có thể di chuyển từ Auth Lobby."
                        );
                    }

                    visibilityService.refresh();
                }
        );
    }

    private void retryForm(Player player, UUID playerId) {
        Bukkit.getScheduler().runTaskLater(
                plugin,
                () -> {
                    if (!player.isOnline()) {
                        return;
                    }

                    if (!stateManager.isPending(playerId)) {
                        return;
                    }

                    if (authService.isAuthenticated(playerId)) {
                        return;
                    }

                    formCoordinator.openInitialForm(player);
                },
                20L
        );
    }
}
