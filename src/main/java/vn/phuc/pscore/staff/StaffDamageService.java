package vn.phuc.pscore.staff;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** One-shot raw melee damage overrides for Staff Mode. */
public final class StaffDamageService implements Listener {

    private final Map<UUID, Double> pendingDamage =
            new ConcurrentHashMap<>();

    public void arm(Player player, double damage) {
        pendingDamage.put(player.getUniqueId(), damage);
    }

    public void clear(Player player) {
        if (player != null) {
            pendingDamage.remove(player.getUniqueId());
        }
    }

    public void clearAll() {
        pendingDamage.clear();
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onMeleeDamage(EntityDamageByEntityEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();

        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            return;
        }

        if (!(event.getDamager() instanceof Player attacker)) {
            return;
        }

        Double damage = pendingDamage.remove(attacker.getUniqueId());

        if (damage == null) {
            return;
        }

        if (!StaffModeAccess.isGlobalModeEnabled()) {
            attacker.sendMessage(
                    "§cStaff Mode đã tắt; cú đánh đặc biệt đã bị hủy."
            );
            return;
        }

        event.setDamage(damage);

        attacker.sendMessage(
                "§aĐã sử dụng cú đánh đặc biệt với sát thương cơ bản §f"
                        + format(damage)
                        + "§a. Lệnh chỉ áp dụng cho một đòn đánh cận chiến."
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (StaffModeAccess.isEligible(event.getPlayer())) {
            clearAll();
        } else {
            clear(event.getPlayer());
        }
    }

    private String format(double amount) {
        if (amount == Math.rint(amount)) {
            return Long.toString((long) amount);
        }

        return Double.toString(amount);
    }
}
