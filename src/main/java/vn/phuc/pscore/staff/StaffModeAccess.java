package vn.phuc.pscore.staff;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.concurrent.atomic.AtomicReference;

/** Shared bridge for features that must obey the Owner-controlled Staff Mode. */
public final class StaffModeAccess {

    private static final AtomicReference<StaffModeService> ACTIVE =
            new AtomicReference<>();

    private StaffModeAccess() {
    }

    public static void bind(StaffModeService service) {
        if (service == null) {
            throw new IllegalArgumentException("StaffModeService cannot be null.");
        }
        ACTIVE.set(service);
    }

    public static void unbind(StaffModeService service) {
        if (service != null) {
            ACTIVE.compareAndSet(service, null);
        }
    }

    /** True only for the designated Owner while their session mode is enabled. */
    public static boolean isEnabled(Player player) {
        StaffModeService service = ACTIVE.get();
        return service != null && service.hasActiveMode(player);
    }

    /** Console is not subject to a player's session mode. */
    public static boolean hasActiveMode(CommandSender sender) {
        return !(sender instanceof Player player) || isEnabled(player);
    }

    /** Global gate used by Spectator tools and System price management. */
    public static boolean isGlobalModeEnabled() {
        StaffModeService service = ACTIVE.get();
        return service != null && service.isGlobalModeEnabled();
    }

    public static boolean isEligible(Player player) {
        StaffModeService service = ACTIVE.get();
        return service != null && service.isEligible(player);
    }
}
