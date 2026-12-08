package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Central source of AH, Order and Home limits for every rank. */
public final class RoleLimitService {

    private static final Set<String> RANK_LIMIT_ROLES = Set.of(
            "owner",
            "admin",
            "helper",
            "spectator",
            "system",
            "media",
            "donator"
    );

    private final RoleService roleService;

    public RoleLimitService(RoleService roleService) {
        this.roleService = Objects.requireNonNull(roleService, "roleService");
    }

    public String getRoleId(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        if (Bukkit.getOfflinePlayer(playerId).isOp()) {
            return RoleDisplayService.isSoleOwner(playerId) ? "owner" : "";
        }
        return roleService.find(playerId)
                .map(RoleAssignment::roleId)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .orElse("");
    }

    public boolean hasRankBenefits(UUID playerId) {
        return RANK_LIMIT_ROLES.contains(getRoleId(playerId));
    }

    public int getHomeLimit(UUID playerId) {
        return hasRankBenefits(playerId) ? 4 : 3;
    }

    public int getAuctionListingLimit(UUID playerId) {
        return hasRankBenefits(playerId) ? 25 : 20;
    }

    public int getOrderLimit(UUID playerId) {
        return hasRankBenefits(playerId) ? 15 : 10;
    }
}
