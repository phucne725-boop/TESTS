package vn.phuc.pscore.moderation;

import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.staff.OwnerIdentityService;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent suspect evidence, review queue and high-confidence auto-ban policy. */
public final class SuspectService {

    public static final long DISMISS_MILLIS =
            10L * 60L * 1_000L;

    private static final long EVIDENCE_RETENTION_MILLIS =
            30L * 24L * 60L * 60L * 1_000L;

    private final PSCore plugin;
    private final BanService banService;
    private final SuspectEvidenceRepository repository;

    private final Map<UUID, SuspectEntry> suspects =
            new LinkedHashMap<>();

    private final Map<UUID, DismissedSuspect> dismissed =
            new HashMap<>();

    private final Set<UUID> autoBannedThisSession =
            new HashSet<>();

    private boolean enabled;

    public SuspectService(
            PSCore plugin,
            BanService banService
    ) {
        this.plugin = plugin;
        this.banService = banService;

        this.repository = new SuspectEvidenceRepository(
                plugin.getDatabaseManager()
        );

        reload();
        loadPersistedEvidence();
    }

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
     * The actual Owner UUID alone is exempt.
     * OP and permissions do not grant immunity.
     */
    public boolean isExempt(Player player) {
        return player == null
                || OwnerIdentityService.isOwner(player.getUniqueId());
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

        UUID uuid = player.getUniqueId();

        if (dismissed.containsKey(uuid)
                || autoBannedThisSession.contains(uuid)) {
            return;
        }

        long now = System.currentTimeMillis();

        SuspectEntry entry = suspects.computeIfAbsent(
                uuid,
                ignored -> new SuspectEntry(
                        uuid,
                        player.getName(),
                        player.getWorld().getName(),
                        now
                )
        );

        int safeWeight = Math.max(
                1,
                Math.min(10, weight)
        );

        String safeReason =
                reason == null || reason.isBlank()
                        ? "Dấu hiệu bất thường"
                        : reason;

        String safeDetail =
                detail == null ? "" : detail;

        entry.addEvidence(
                player.getName(),
                player.getWorld().getName(),
                safeReason,
                safeDetail,
                safeWeight,
                now
        );

        try {
            repository.save(
                    uuid,
                    player.getName(),
                    player.getWorld().getName(),
                    safeReason,
                    safeDetail,
                    safeWeight,
                    now
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().severe(
                    "Không thể lưu bằng chứng Anti-Cheat: "
                            + exception.getMessage()
            );
        }

        evaluateAutoBan(player, entry, now);
    }

    private void loadPersistedEvidence() {
        long cutoff = System.currentTimeMillis()
                - EVIDENCE_RETENTION_MILLIS;

        try {
            repository.deleteOlderThan(cutoff);

            for (SuspectEvidenceRepository.EvidenceRecord record
                    : repository.loadRecent(cutoff)) {

                if (OwnerIdentityService.isOwner(record.uuid())) {
                    continue;
                }

                SuspectEntry entry = suspects.computeIfAbsent(
                        record.uuid(),
                        ignored -> new SuspectEntry(
                                record.uuid(),
                                record.name(),
                                record.world(),
                                record.detectedAt()
                        )
                );

                entry.addEvidence(
                        record.name(),
                        record.world(),
                        record.reason(),
                        record.detail(),
                        record.weight(),
                        record.detectedAt()
                );
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().severe(
                    "Không thể khôi phục danh sách /sus: "
                            + exception.getMessage()
            );
        }
    }

    private void evaluateAutoBan(
            Player player,
            SuspectEntry entry,
            long now
    ) {
        if (!plugin.getConfig().getBoolean(
                "sus.auto-ban.enabled",
                true
        )) {
            return;
        }

        int scoreRequired = plugin.getConfig().getInt(
                "sus.auto-ban.minimum-score",
                30
        );

        int checksRequired = plugin.getConfig().getInt(
                "sus.auto-ban.minimum-distinct-checks",
                3
        );

        int evidenceRequired = plugin.getConfig().getInt(
                "sus.auto-ban.minimum-evidence",
                8
        );

        if (entry.score() < scoreRequired
                || entry.distinctChecks() < checksRequired
                || entry.evidenceCount() < evidenceRequired) {
            return;
        }

        if (OwnerIdentityService.isOwner(player.getUniqueId())) {
            return;
        }

        autoBannedThisSession.add(player.getUniqueId());

        String reason = "PSCore Anti-Cheat: nhiều bằng chứng độc lập ("
                + entry.distinctChecks()
                + " loại kiểm tra, "
                + entry.evidenceCount()
                + " bằng chứng, điểm "
                + entry.score()
                + ")";

        long durationHours = plugin.getConfig().getLong(
                "sus.auto-ban.duration-hours",
                0L
        );

        Long expiry = durationHours <= 0
                ? null
                : now + durationHours * 60L * 60L * 1_000L;

        try {
            banService.ban(
                    new PlayerBan(
                            player.getUniqueId(),
                            player.getName(),
                            null,
                            "PSCore Anti-Cheat",
                            reason,
                            now,
                            expiry
                    )
            );

            plugin.getLogger().warning(
                    "Auto-ban Anti-Cheat: "
                            + player.getName()
                            + " (" + player.getUniqueId()
                            + "), score=" + entry.score()
            );

        } catch (RuntimeException exception) {
            autoBannedThisSession.remove(
                    player.getUniqueId()
            );

            plugin.getLogger().severe(
                    "Không thể áp dụng Auto-Ban cho "
                            + player.getName()
                            + ": " + exception.getMessage()
            );
        }
    }

    public List<SuspectEntry> getSuspects() {
        restoreExpiredDismissals();

        List<SuspectEntry> result =
                new ArrayList<>(suspects.values());

        result.sort(
                Comparator.comparingInt(SuspectEntry::score)
                        .reversed()
                        .thenComparing(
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
                        System.currentTimeMillis() + DISMISS_MILLIS
                )
        );

        return true;
    }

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

            if (item.getValue().expiresAtMillis() <= now) {
                suspects.putIfAbsent(
                        item.getKey(),
                        item.getValue().entry()
                );

                iterator.remove();
            }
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
