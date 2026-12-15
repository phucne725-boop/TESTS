package vn.phuc.pscore.moderation;

import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.staff.OwnerIdentityService;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Tracks evidence without automatically punishing suspected players.
 */
public final class SuspectService {

    public static final long DISMISS_MILLIS =
            10L * 60L * 1_000L;

    private final PSCore plugin;

    private final Map<UUID, SuspectEntry> suspects =
            new LinkedHashMap<>();

    private final Map<UUID, DismissedSuspect> dismissed =
            new HashMap<>();

    private boolean enabled;

    public SuspectService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        reload();
    }

    /**
     * Reloads detection settings and immediately restores hidden suspects.
     */
    public void reload() {
        plugin.reloadConfig();

        enabled = plugin.getConfig().getBoolean(
                "sus.enabled",
                true
        );

        restoreAllDismissed();
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Only the designated Owner UUID is exempt.
     *
     * Admin, Helper, Media, Donator, System, OP and other
     * permission holders are still monitored.
     */
    public boolean isExempt(Player player) {
        if (player == null) {
            return true;
        }

        UUID ownerUuid = OwnerIdentityService.getOwnerUuid();

        return ownerUuid != null
                && ownerUuid.equals(player.getUniqueId());
    }

    public double getDouble(
            String path,
            double fallback
    ) {
        return plugin.getConfig().getDouble(path, fallback);
    }

    public int getInt(
            String path,
            int fallback
    ) {
        return plugin.getConfig().getInt(path, fallback);
    }

    /**
     * Adds evidence to /sus.
     */
    public void report(
            Player player,
            String reason,
            String detail,
            int weight
    ) {
        if (!enabled
                || player == null
                || !player.isOnline()
                || isExempt(player)) {
            return;
        }

        restoreExpiredDismissals();

        UUID playerId = player.getUniqueId();

        if (dismissed.containsKey(playerId)) {
            return;
        }

        long now = System.currentTimeMillis();

        SuspectEntry entry = suspects.computeIfAbsent(
                playerId,
                ignored -> new SuspectEntry(
                        playerId,
                        player.getName(),
                        player.getWorld().getName(),
                        now
                )
        );

        entry.addEvidence(
                player.getName(),
                player.getWorld().getName(),
                reason,
                detail,
                weight,
                now
        );
    }

    public List<SuspectEntry> getSuspects() {
        restoreExpiredDismissals();

        List<SuspectEntry> result =
                new ArrayList<>(suspects.values());

        result.sort(
                Comparator.comparingInt(
                        SuspectEntry::score
                ).reversed().thenComparing(
                        Comparator.comparingLong(
                                SuspectEntry::lastDetectedAt
                        ).reversed()
                )
        );

        return List.copyOf(result);
    }

    public SuspectEntry find(UUID playerId) {
        restoreExpiredDismissals();

        return playerId == null
                ? null
                : suspects.get(playerId);
    }

    public boolean dismiss(UUID playerId) {
        if (playerId == null) {
            return false;
        }

        SuspectEntry entry = suspects.remove(playerId);

        if (entry == null) {
            return false;
        }

        dismissed.put(
                playerId,
                new DismissedSuspect(
                        entry,
                        System.currentTimeMillis()
                                + DISMISS_MILLIS
                )
        );

        return true;
    }

    /**
     * Expired hidden suspects are restored, not discarded.
     */
    public void removeOfflineDismissals() {
        restoreExpiredDismissals();
    }

    public int getDismissedCount() {
        restoreExpiredDismissals();
        return dismissed.size();
    }

    private void restoreExpiredDismissals() {
        long now = System.currentTimeMillis();

        Iterator<Map.Entry<UUID, DismissedSuspect>> iterator =
                dismissed.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, DismissedSuspect> item =
                    iterator.next();

            DismissedSuspect hidden = item.getValue();

            if (hidden.expiresAtMillis() > now) {
                continue;
            }

            suspects.putIfAbsent(
                    item.getKey(),
                    hidden.entry()
            );

            iterator.remove();
        }
    }

    private void restoreAllDismissed() {
        for (Map.Entry<UUID, DismissedSuspect> item
                : dismissed.entrySet()) {

            suspects.putIfAbsent(
                    item.getKey(),
                    item.getValue().entry()
            );
        }

        dismissed.clear();
    }

    private record DismissedSuspect(
            SuspectEntry entry,
            long expiresAtMillis
    ) {
    }
}
