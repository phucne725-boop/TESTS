
package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Central configurable source of Home, Auction House and Order quotas. */
public final class RoleLimitService {

    private final RoleService roleService;
    private final RoleConfigLoader roleConfig;

    public RoleLimitService(RoleService roleService) {
        this(roleService, PSCore.getInstance().requireFeature(RoleConfigLoader.class));
    }

    public RoleLimitService(RoleService roleService, RoleConfigLoader roleConfig) {
        this.roleService = Objects.requireNonNull(roleService, "roleService");
        this.roleConfig = Objects.requireNonNull(roleConfig, "roleConfig");
    }

    /** Backward-compatible primary role lookup. */
    public String getRoleId(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        if (isSoleOwner(playerId)) {
            return "owner";
        }
        return roleService.find(playerId).map(RoleAssignment::roleId).orElse("");
    }

    public List<String> getRoleIds(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        List<String> result = new ArrayList<>();
        if (isSoleOwner(playerId)) {
            result.add("owner");
        }
        for (RoleAssignment assignment : roleService.findAll(playerId)) {
            if (!result.contains(assignment.roleId())) {
                result.add(assignment.roleId());
            }
        }
        return List.copyOf(result);
    }

    public boolean hasRankBenefits(UUID playerId) {
        if (isSurvival(playerId) && !roleConfig.applyRankBenefitsToSurvival()) {
            return false;
        }
        if (getRoleIds(playerId).isEmpty()) {
            return false;
        }
        return getHomeLimit(playerId) != roleConfig.getDefaultLimit("homes")
                || getAuctionListingLimit(playerId) != roleConfig.getDefaultLimit("auction-listings")
                || getOrderLimit(playerId) != roleConfig.getDefaultLimit("active-orders");
    }

    public int getHomeLimit(UUID playerId) {
        return getEffectiveLimit(playerId, "homes");
    }

    public int getAuctionListingLimit(UUID playerId) {
        return getEffectiveLimit(playerId, "auction-listings");
    }

    public int getOrderLimit(UUID playerId) {
        return getEffectiveLimit(playerId, "active-orders");
    }

    private int getEffectiveLimit(UUID playerId, String limitKey) {
        int defaultLimit = roleConfig.getDefaultLimit(limitKey);
        if (isSurvival(playerId) && !roleConfig.applyRankBenefitsToSurvival()) {
            return defaultLimit;
        }

        List<String> roleIds = getRoleIds(playerId);
        if (roleIds.isEmpty()) {
            return defaultLimit;
        }

        int effective = roleConfig.getRoleLimit(roleIds.get(0), limitKey);
        for (int index = 1; index < roleIds.size(); index++) {
            int candidate = roleConfig.getRoleLimit(roleIds.get(index), limitKey);
            effective = Math.max(effective, candidate);
        }
        return effective;
    }

    private boolean isSoleOwner(UUID playerId) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(playerId);
        return offline.isOp() && RoleDisplayService.isSoleOwner(playerId);
    }

    private boolean isSurvival(UUID playerId) {
        try {
            ClusterFeatureModule clusters = PSCore.getInstance().getFeature(
                    ClusterFeatureModule.class
            );
            return clusters != null
                    && clusters.getCluster(playerId).orElse(null) == ClusterId.SURVIVAL;
        } catch (IllegalStateException ignored) {
            return false;
        }
    }
}
