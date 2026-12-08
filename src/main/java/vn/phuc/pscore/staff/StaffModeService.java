package vn.phuc.pscore.staff;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Session-scoped Staff Mode. It never grants, removes, or changes a role. */
public final class StaffModeService implements Listener {

    private static final Set<String> STAFF_ROLE_IDS = Set.of(
            "admin",
            "spectator",
            "system"
    );

    private final RoleDisplayService roles;

    private final Set<UUID> enabledPlayers =
            ConcurrentHashMap.newKeySet();

    public StaffModeService(RoleDisplayService roles) {
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    public boolean isEligible(Player player) {
        if (player == null) {
            return false;
        }

        if (player.isOp()
                || player.hasPermission("pscore.admin")
                || player.hasPermission("pscore.role.manage")
                || player.hasPermission("pscore.staff.announce")
                || player.hasPermission("pscore.staff.invsee")
                || player.hasPermission("pscore.staff.reset-account")) {
            return true;
        }

        return roles.getRole(player)
                .map(role -> STAFF_ROLE_IDS.contains(
                        role.id().toLowerCase(Locale.ROOT)
                ))
                .orElse(false);
    }

    public boolean isEnabled(UUID playerId) {
        return playerId != null
                && enabledPlayers.contains(playerId);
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
        if (player == null
                || !enabledPlayers.contains(player.getUniqueId())) {
            return false;
        }

        // A revoked role/permission immediately ends the active staff session.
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
