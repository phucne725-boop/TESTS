
package vn.phuc.pscore.quest;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Assigns one random quest per player per Vietnam calendar day. */
public final class DailyQuestService {

    public static final ZoneId SERVER_ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    private final DailyQuestRepository repository;
    private final ClusterFeatureModule clusters;

    public DailyQuestService(
            DailyQuestRepository repository,
            ClusterFeatureModule clusters
    ) {
        this.repository = repository;
        this.clusters = clusters;
    }

    public LocalDate today() {
        return LocalDate.now(SERVER_ZONE);
    }

    /** Gets or creates this player's individual quest for today's date. */
    public Optional<DailyQuestAssignment> getToday(Player player) {
        if (!isSurvival(player)) {
            return Optional.empty();
        }

        UUID playerId = player.getUniqueId();
        LocalDate date = today();

        Optional<DailyQuestAssignment> existing =
                repository.find(playerId, date);

        if (existing.isPresent()) {
            return existing;
        }

        String previousKey = repository.findQuestKey(
                playerId,
                date.minusDays(1)
        ).orElse("");

        List<DailyQuestDefinition> choices = new ArrayList<>(
                Arrays.asList(DailyQuestDefinition.values())
        );

        if (choices.size() > 1) {
            choices.removeIf(quest -> quest.key().equals(previousKey));
        }

        DailyQuestDefinition selected = choices.get(
                ThreadLocalRandom.current().nextInt(choices.size())
        );

        repository.insertIfAbsent(
                playerId,
                date,
                selected.key()
        );

        // INSERT OR IGNORE ensures simultaneous requests keep the first assignment.
        return repository.find(playerId, date);
    }

    public int pendingRewardCount(UUID playerId) {
        return repository.countPendingRewards(playerId);
    }

    public Optional<DailyQuestAssignment> pendingReward(UUID playerId) {
        return repository.findOldestPendingReward(playerId);
    }

    public boolean record(
            Player player,
            DailyQuestDefinition.Objective objective,
            String target,
            int amount
    ) {
        return record(player, objective, target, amount, null);
    }

    public boolean recordUnique(
            Player player,
            DailyQuestDefinition.Objective objective,
            String target,
            String uniqueValue
    ) {
        return record(
                player,
                objective,
                target,
                1,
                uniqueValue
        );
    }

    private boolean record(
            Player player,
            DailyQuestDefinition.Objective objective,
            String target,
            int amount,
            String uniqueValue
    ) {
        if (amount <= 0 || !isSurvival(player)) {
            return false;
        }

        Optional<DailyQuestAssignment> assignmentOptional =
                getToday(player);

        if (assignmentOptional.isEmpty()) {
            return false;
        }

        DailyQuestAssignment before = assignmentOptional.get();
        if (before.status() != DailyQuestAssignment.Status.ACTIVE) {
            return false;
        }

        DailyQuestDefinition definition =
                DailyQuestDefinition.fromKey(before.questKey()).orElse(null);

        if (definition == null
                || definition.objective() != objective
                || !definition.matchesTarget(target)) {
            return false;
        }

        DailyQuestAssignment after = uniqueValue == null
                ? repository.increment(
                        player.getUniqueId(),
                        before.questDate(),
                        amount,
                        definition.goal()
                )
                : repository.addUnique(
                        player.getUniqueId(),
                        before.questDate(),
                        uniqueValue,
                        definition.goal()
                );

        if (after != null
                && before.status() == DailyQuestAssignment.Status.ACTIVE
                && after.status() == DailyQuestAssignment.Status.COMPLETED) {
            player.sendMessage(
                    "§a§lNHIỆM VỤ HOÀN THÀNH! §f"
                            + definition.displayName()
            );
            player.sendMessage(
                    "§eHãy đến gặp NPC Nhiệm Vụ tại Survival để nhận phần thưởng."
            );
        }

        return after != null && after.progress() > before.progress();
    }

    /** Claims the oldest completed reward, including rewards from earlier days. */
    public boolean claimNext(Player player) {
        if (!isSurvival(player)) {
            player.sendMessage(
                    "§cNPC Nhiệm Vụ chỉ hoạt động trong cụm Survival."
            );
            return false;
        }

        Optional<DailyQuestAssignment> pending =
                repository.findOldestPendingReward(player.getUniqueId());

        if (pending.isEmpty()) {
            player.sendMessage(
                    "§eBạn chưa có phần thưởng nhiệm vụ nào đang chờ nhận."
            );
            return false;
        }

        DailyQuestAssignment assignment = pending.get();
        DailyQuestDefinition definition =
                DailyQuestDefinition.fromKey(assignment.questKey()).orElse(null);

        if (definition == null) {
            player.sendMessage(
                    "§cKhông tìm thấy dữ liệu nhiệm vụ. Hãy báo Owner."
            );
            return false;
        }

        List<ItemStack> rewards = definition.rewards().stream()
                .map(reward -> new ItemStack(
                        reward.material(),
                        reward.amount()
                ))
                .toList();

        // Simulate inventory capacity before marking the reward as claimed.
        Inventory simulation = Bukkit.createInventory(null, 36);
        simulation.setContents(player.getInventory().getStorageContents());

        for (ItemStack reward : rewards) {
            Map<Integer, ItemStack> overflow =
                    simulation.addItem(reward.clone());

            if (!overflow.isEmpty()) {
                player.sendMessage(
                        "§cTúi đồ không đủ chỗ. Hãy dọn túi trước khi nhận thưởng."
                );
                return false;
            }
        }

        if (!repository.markClaimed(assignment)) {
            player.sendMessage(
                    "§ePhần thưởng này vừa được xử lý. Hãy mở lại NPC."
            );
            return false;
        }

        for (ItemStack reward : rewards) {
            Map<Integer, ItemStack> overflow =
                    player.getInventory().addItem(reward.clone());

            for (ItemStack leftover : overflow.values()) {
                player.getWorld().dropItemNaturally(
                        player.getLocation(),
                        leftover
                );
            }
        }

        player.sendMessage(
                "§aBạn đã nhận thưởng nhiệm vụ §f"
                        + definition.displayName() + "§a!"
        );
        return true;
    }

    private boolean isSurvival(Player player) {
        return player != null
                && clusters.getCluster(player).orElse(null)
                        == ClusterId.SURVIVAL;
    }
}
