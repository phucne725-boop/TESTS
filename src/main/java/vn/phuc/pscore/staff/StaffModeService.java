package vn.phuc.pscore.staff;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Session-only Owner Staff Mode. It never changes an assigned rank. */
public final class StaffModeService implements Listener {

    private final RoleDisplayService roles;
    private final Set<UUID> enabledPlayers = ConcurrentHashMap.newKeySet();

    public StaffModeService(RoleDisplayService roles) {
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    /** The unique server Owner (OP) alone may toggle Staff Mode. */
    public boolean isEligible(Player player) {
        return player != null && roles.isOwner(player);
    }

    public boolean isEnabled(UUID playerId) {
        return playerId != null && enabledPlayers.contains(playerId);
    }

    public boolean enable(Player player) {
        Objects.requireNonNull(player, "player");
        if (!isEligible(player)) {
            return false;
        }
        return enabledPlayers.add(player.getUniqueId());
    }

    public boolean disable(Player player) {
        Objects.requireNonNull(player, "player");
        return enabledPlayers.remove(player.getUniqueId());
    }

    public boolean hasActiveMode(Player player) {
        if (player == null || !enabledPlayers.contains(player.getUniqueId())) {
            return false;
        }
        if (!isEligible(player)) {
            enabledPlayers.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        disable(event.getPlayer());
    }

    public void clear() {
        enabledPlayers.clear();
    }
}
