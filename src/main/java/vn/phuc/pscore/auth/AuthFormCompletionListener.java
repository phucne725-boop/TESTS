package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;

import java.util.Objects;
import java.util.UUID;

/** Completes authentication, then requires the player to select a cluster. */
public final class AuthFormCompletionListener implements Listener {

    private final Plugin plugin;
    private final AuthService authService;
    private final AuthLobbyStateManager stateManager;
    private final AuthLobbyTimeoutManager timeoutManager;
    private final AuthLobbyVisibilityService visibilityService;
    private final AuthReturnLocationService locationService;
    private final AuthMethodSelectionListener selectionListener;

    public AuthFormCompletionListener(
            Plugin plugin,
            AuthService authService,
            AuthLobbyStateManager stateManager,
            AuthLobbyTimeoutManager timeoutManager,
            AuthLobbyVisibilityService visibilityService,
            AuthReturnLocationService locationService,
            AuthMethodSelectionListener selectionListener
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.authService = Objects.requireNonNull(authService);
        this.stateManager = Objects.requireNonNull(stateManager);
        this.timeoutManager = Objects.requireNonNull(timeoutManager);
        this.visibilityService = Objects.requireNonNull(visibilityService);
        this.locationService = Objects.requireNonNull(locationService);
        this.selectionListener = Objects.requireNonNull(selectionListener);
    }

    @EventHandler
    public void onFormCompleted(AuthFormCompletedEvent event) {
        if (event.getFormType() == AuthFormType.CHANGE_PASSWORD) {
            return;
        }

        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        if (!event.isSuccessful()) {
            retrySelection(player, playerId);
            return;
        }
        if (!authService.isAuthenticated(playerId)) {
            return;
        }

        stateManager.markAuthenticated(playerId);
        timeoutManager.cancel(playerId);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }

            if (plugin instanceof PSCore core) {
                ClusterFeatureModule clusters = core.getFeature(
                        ClusterFeatureModule.class
                );
                if (clusters == null) {
                    core.getLogger().severe(
                            "Authentication succeeded, but ClusterFeatureModule is unavailable."
                    );
                    player.sendMessage(
                            "§cHệ thống chọn cụm chưa sẵn sàng. Vui lòng báo Owner."
                    );
                    return;
                }
                clusters.openSelection(player);
            }
            visibilityService.refresh();
        });
    }

    private void retrySelection(Player player, UUID playerId) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && stateManager.isPending(playerId)
                    && !authService.isAuthenticated(playerId)) {
                selectionListener.openSelection(player);
            }
        }, 20L);
    }
}
