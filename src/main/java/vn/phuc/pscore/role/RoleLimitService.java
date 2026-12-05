package vn.phuc.pscore.role;

import org.bukkit.Bukkit;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class RoleLimitService {

    private static final Set<String> SPECIAL_ROLES = Set.of(
            "admin",
            "media",
            "spectator",
            "system",
            "helper"
    );

    private final RoleService roleService;

    public RoleLimitService(RoleService roleService) {
        this.roleService = Objects.requireNonNull(
                roleService,
                "roleService"
        );
    }

    public String getRoleId(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        if (Bukkit.getOfflinePlayer(playerId).isOp()) {
            return "admin";
        }

        return roleService.find(playerId)
                .map(RoleAssignment::roleId)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .orElse("");
    }

    public boolean hasSpecialLimits(UUID playerId) {
        return SPECIAL_ROLES.contains(getRoleId(playerId));
    }

    public int getHomeLimit(UUID playerId) {
        return hasSpecialLimits(playerId) ? 4 : 3;
    }

    public int getAuctionListingLimit(UUID playerId) {
        return hasSpecialLimits(playerId) ? 25 : 20;
    }

    public int getOrderLimit(UUID playerId) {
        return hasSpecialLimits(playerId) ? 15 : 10;
    }
}
