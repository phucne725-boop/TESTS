package vn.phuc.pscore.staff;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.concurrent.atomic.AtomicReference;

/** Shared bridge for staff commands registered by different feature modules. */
public final class StaffModeAccess {

    private static final AtomicReference<StaffModeService> ACTIVE =
            new AtomicReference<>();

    private StaffModeAccess() {
    }

    public static void bind(StaffModeService service) {
        if (service == null) {
            throw new IllegalArgumentException(
                    "StaffModeService cannot be null."
            );
        }

        ACTIVE.set(service);
    }

    public static void unbind(StaffModeService service) {
        if (service != null) {
            ACTIVE.compareAndSet(service, null);
        }
    }

    public static boolean isEnabled(Player player) {
        StaffModeService service = ACTIVE.get();

        return service != null
                && service.hasActiveMode(player);
    }

    /** Console is not subject to a player Staff Mode session. */
    public static boolean hasActiveMode(CommandSender sender) {
        return !(sender instanceof Player player)
                || isEnabled(player);
    }

    public static boolean isEligible(Player player) {
        StaffModeService service = ACTIVE.get();

        return service != null
                && service.isEligible(player);
    }
}
