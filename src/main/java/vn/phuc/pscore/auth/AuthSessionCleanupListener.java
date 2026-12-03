package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Objects;

public final class AuthSessionCleanupListener implements Listener {

    private final AuthService authService;
    private final AuthFormCoordinator formCoordinator;
    private final AuthFormProviderRegistry providerRegistry;
    private final AuthLobbyStateManager stateManager;
    private final AuthLobbyTimeoutManager timeoutManager;

    public AuthSessionCleanupListener(
            AuthService authService,
            AuthFormCoordinator formCoordinator,
            AuthFormProviderRegistry providerRegistry,
            AuthLobbyStateManager stateManager,
            AuthLobbyTimeoutManager timeoutManager
    ) {
        this.authService = Objects.requireNonNull(authService);
        this.formCoordinator = Objects.requireNonNull(formCoordinator);
        this.providerRegistry = Objects.requireNonNull(providerRegistry);
        this.stateManager = Objects.requireNonNull(stateManager);
        this.timeoutManager = Objects.requireNonNull(timeoutManager);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();

        /*
         * A disconnected player must authenticate again
         * when joining the server next time.
         */
        authService.logout(player.getUniqueId());

        formCoordinator.cancel(player.getUniqueId());

        providerRegistry.find(player).ifPresent(
                provider -> provider.close(player)
        );

        timeoutManager.cancel(player.getUniqueId());
        stateManager.remove(player.getUniqueId());
    }
}
