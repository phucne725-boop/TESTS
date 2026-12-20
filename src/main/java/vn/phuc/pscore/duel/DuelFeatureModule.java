package vn.phuc.pscore.duel;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldBorder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auth.AuthFormCompletedEvent;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.AccountRepository;
import vn.phuc.pscore.economy.AccountSnapshot;
import vn.phuc.pscore.economy.EconomyTransaction;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.economy.SqliteAccountRepository;
import vn.phuc.pscore.economy.SqliteTransactionRepository;
import vn.phuc.pscore.economy.TransactionRepository;
import vn.phuc.pscore.economy.TransactionStatus;
import vn.phuc.pscore.economy.TransactionType;
import vn.phuc.pscore.settings.DuelInvitePreferenceAccess;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Duel implementation for PS-SMP.
 *
 * A selected round count is the total number of rounds played. The match
 * winner is determined by the number of rounds won after all configured rounds.
 * Money stakes are escrowed in one SQLite transaction. Player state
 * snapshots are persisted before teleporting into an arena so an interrupted
 * match can be recovered after a restart.
 */
public final class DuelFeatureModule
        implements PSCore.FeatureModule, CommandExecutor, Listener {

    private static final int ARENA_SIZE = 100;
    private static final int ARENA_FLOOR_Y = 100;
    private static final long BORDER_SHRINK_SECONDS = 10L * 60L;
    private static final int DUEL_MENU_SIZE = 54;
    private static final int DUEL_PLAYER_PAGE_SIZE = 44;
    private final Map<UUID, Invitation> invitationsByTarget = new HashMap<>();
    private final Map<UUID, Match> matchesByPlayer = new HashMap<>();
    private final Map<ArenaType, Match> matchesByArena = new EnumMap<>(ArenaType.class);
    private final Map<UUID, PostGame> postGames = new HashMap<>();
    private final Set<UUID> internalTeleports = new HashSet<>();
    private final Map<UUID, PendingRestore> pendingRespawnRestores = new HashMap<>();

    private PSCore plugin;
    private DuelStore store;
    private DuelBetInputService betInput;
    private BukkitTask inviteExpiryTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.store = new DuelStore(plugin.getDatabaseManager());
        this.betInput = new DuelBetInputService(plugin);

        recoverInterruptedMatches();
        register("duel");
        register("leavefight");
        Bukkit.getPluginManager().registerEvents(this, plugin);

        inviteExpiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::expireInvitations,
                20L,
                20L
        );
    }

    private void register(String name) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }
        command.setExecutor(this);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        String name = command.getName().toLowerCase(Locale.ROOT);

        if (name.equals("leavefight")) {
            return leaveFight(sender);
        }
        return duelCommand(sender, args);
    }

    private boolean duelCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("accept")) {
            acceptInvite(player);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("deny")) {
            denyInvite(player);
            return true;
        }
        if (args.length > 1) {
            player.sendMessage("§eSử dụng: §f/duel [người chơi|accept|deny]");
            return true;
        }

        if (args.length == 1) {
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                target = Bukkit.getOnlinePlayers().stream()
                        .filter(candidate -> candidate.getName().equalsIgnoreCase(args[0]))
                        .findFirst()
                        .orElse(null);
            }
            String reason = validateChallenge(player, target);
            if (reason != null) {
                player.sendMessage(reason);
                return true;
            }
            openConfigurationMenu(
                    player,
                    target,
                    new DuelMenuConfiguration(target.getUniqueId())
            );
            return true;
        }

        Invitation incoming = invitationsByTarget.get(player.getUniqueId());
        if (incoming != null && incoming.expiresAtMillis >= System.currentTimeMillis()) {
            sendInvitationDetails(player, incoming);
            player.sendMessage("§eDùng §f/duel accept §eđể chấp nhận hoặc §f/duel deny §eđể từ chối.");
            return true;
        }
        openPlayerSelectionMenu(player, 0);
        return true;
    }

    private void openPlayerSelectionMenu(Player player, int page) {
        if (isBusy(player) || store.hasRecovery(player.getUniqueId())) {
            player.sendMessage("§cBạn không thể mở Duel khi đang đấu hoặc còn dữ liệu Duel cần khôi phục.");
            return;
        }

        List<? extends Player> eligible = Bukkit.getOnlinePlayers().stream()
                .filter(target -> !target.getUniqueId().equals(player.getUniqueId()))
                .filter(target -> !isBusy(target))
                .filter(target -> !store.hasRecovery(target.getUniqueId()))
                .sorted((first, second) -> first.getName().compareToIgnoreCase(second.getName()))
                .toList();

        int maxPage = Math.max(0, (eligible.size() - 1) / DUEL_PLAYER_PAGE_SIZE);
        int safePage = Math.max(0, Math.min(page, maxPage));
        int start = safePage * DUEL_PLAYER_PAGE_SIZE;
        int end = Math.min(eligible.size(), start + DUEL_PLAYER_PAGE_SIZE);
        List<UUID> pagePlayers = eligible.subList(start, end).stream()
                .map(Player::getUniqueId)
                .toList();

        DuelMenuHolder holder = new DuelMenuHolder(
                player.getUniqueId(), DuelMenuPage.PLAYER_SELECT, safePage,
                pagePlayers, null, null
        );
        Inventory inventory = Bukkit.createInventory(
                holder, DUEL_MENU_SIZE, "§8PS-Smp §7» §6Chọn đối thủ Duel"
        );
        holder.setInventory(inventory);
        fillMenu(inventory);

        for (int index = 0; index < pagePlayers.size(); index++) {
            UUID targetId = pagePlayers.get(index);
            Player target = Bukkit.getPlayer(targetId);
            if (target == null || !target.isOnline()) continue;
            int slot = index >= 4 ? index + 1 : index;
            inventory.setItem(slot, menuItem(
                    Material.PLAYER_HEAD,
                    "§f" + target.getName(),
                    "§7Chọn người chơi này làm đối thủ.",
                    "§eNhấn để tiếp tục cấu hình Duel."
            ));
        }

        inventory.setItem(4, menuItem(
                Material.DIAMOND_SWORD,
                "§6§lDUEL PS-SMP",
                "§7Chọn người chơi muốn thách đấu.",
                "§7Sau đó cấu hình bản đồ, round và chế độ đấu."
        ));
        inventory.setItem(49, menuItem(
                Material.BARRIER, "§cĐóng menu", "§7Không gửi lời mời Duel."
        ));
        if (safePage > 0) {
            inventory.setItem(45, menuItem(
                    Material.ARROW, "§eTrang trước", "§7Quay về danh sách trước."
            ));
        }
        if (end < eligible.size()) {
            inventory.setItem(53, menuItem(
                    Material.ARROW, "§eTrang sau", "§7Xem thêm người chơi."
            ));
        }
        if (eligible.isEmpty()) {
            inventory.setItem(22, menuItem(
                    Material.BARRIER,
                    "§cKhông có đối thủ phù hợp",
                    "§7Hiện không có người chơi trực tuyến nào",
                    "§7đủ điều kiện để tham gia Duel."
            ));
        }

        player.openInventory(inventory);
    }

    private void openConfigurationMenu(
            Player player,
            Player target,
            DuelMenuConfiguration configuration
    ) {
        if (!target.isOnline()) {
            player.sendMessage("§cNgười chơi đã ngoại tuyến.");
            openPlayerSelectionMenu(player, 0);
            return;
        }
        DuelMenuHolder holder = new DuelMenuHolder(
                player.getUniqueId(), DuelMenuPage.CONFIGURE, 0,
                List.of(), configuration, null
        );
        Inventory inventory = Bukkit.createInventory(
                holder, DUEL_MENU_SIZE, "§8Duel §7» §eCấu hình trận đấu"
        );
        holder.setInventory(inventory);
        fillMenu(inventory);

        inventory.setItem(4, menuItem(
                Material.WRITABLE_BOOK,
                "§6§lCẤU HÌNH DUEL",
                "§7Đối thủ: §f" + target.getName(),
                "§7Chỉnh bản đồ, số round và chế độ đấu."
        ));
        inventory.setItem(10, menuItem(
                Material.SAND,
                configuration.arena == ArenaType.DESERT ? "§a§lDesert ✓" : "§fDesert",
                "§7Đấu trường sa mạc phẳng.",
                configuration.arena == ArenaType.DESERT ? "§aĐang chọn" : "§eNhấn để chọn"
        ));
        inventory.setItem(12, menuItem(
                Material.GRASS_BLOCK,
                configuration.arena == ArenaType.PLAINS ? "§a§lPlains ✓" : "§fPlains",
                "§7Đấu trường đồng cỏ phẳng.",
                configuration.arena == ArenaType.PLAINS ? "§aĐang chọn" : "§eNhấn để chọn"
        ));
        inventory.setItem(18, menuItem(Material.RED_DYE, "§cGiảm round", "§7Giảm tổng số round của trận."));
        inventory.setItem(22, menuItem(
                Material.PAPER,
                "§e§l" + configuration.roundsToWin + " round tổng",
                "§7Tổng số round: 1–10."
        ));
        inventory.setItem(26, menuItem(Material.LIME_DYE, "§aTăng round", "§7Tăng tổng số round của trận."));
        inventory.setItem(28, menuItem(
                Material.CHEST,
                configuration.mode == DuelMode.DROP_ITEMS ? "§a§lDrop Items ✓" : "§fDrop Items",
                "§7Người thua cuối series làm rơi đồ.",
                configuration.mode == DuelMode.DROP_ITEMS ? "§aĐang chọn" : "§eNhấn để chọn"
        ));
        inventory.setItem(30, menuItem(
                Material.GOLD_INGOT,
                configuration.mode == DuelMode.MONEY_BET ? "§a§lMoney Bet ✓" : "§fMoney Bet",
                "§7Chọn để xác nhận chế độ cược.",
                "§7Sau đó nhập số tiền tùy ý bằng biểu mẫu."
        ));
        inventory.setItem(32, menuItem(
                Material.SUNFLOWER,
                configuration.mode == DuelMode.MONEY_BET
                        && configuration.bet != null && !configuration.bet.isZero()
                        ? "§6§lCược: " + MoneyFormatter.format(configuration.bet)
                        : "§7Cược: Chưa nhập",
                "§7Đây là tiền cược cho mỗi người.",
                "§7Người thắng nhận tổng tiền cược của hai bên."
        ));
        inventory.setItem(45, menuItem(Material.ARROW, "§eQuay lại", "§7Chọn đối thủ khác."));
        inventory.setItem(49, menuItem(
                Material.EMERALD,
                "§a§lXEM THÔNG TIN DUEL",
                "§7Xem lại toàn bộ thông tin trận đấu.",
                "§7Xác nhận ở màn hình tiếp theo để gửi lời mời.",
                configuration.mode == DuelMode.MONEY_BET
                        ? (configuration.bet == null || configuration.bet.isZero()
                                ? "§cBạn cần nhập tiền cược trước."
                                : "§7Cược mỗi người: §6" + MoneyFormatter.format(configuration.bet))
                        : "§7Chế độ không cược tiền."
        ));
        inventory.setItem(53, menuItem(Material.BARRIER, "§cĐóng menu", "§7Hủy cấu hình hiện tại."));
        player.openInventory(inventory);
    }

    private void openBetConfirmationMenu(
            Player player,
            Player target,
            DuelMenuConfiguration configuration
    ) {
        if (!target.isOnline()) {
            player.sendMessage("§cNgười chơi đã ngoại tuyến.");
            openPlayerSelectionMenu(player, 0);
            return;
        }
        DuelMenuHolder holder = new DuelMenuHolder(
                player.getUniqueId(), DuelMenuPage.BET_CONFIRM, 0,
                List.of(), configuration, null
        );
        Inventory inventory = Bukkit.createInventory(
                holder, 27, "§8Duel §7» §6Xác nhận Money Bet"
        );
        holder.setInventory(inventory);
        fillMenu(inventory);
        inventory.setItem(13, menuItem(
                Material.GOLD_INGOT,
                "§6§lCHỌN CHẾ ĐỘ MONEY BET",
                "§7Đối thủ: §f" + target.getName(),
                "§7Bạn sẽ nhập số tiền cược cho mỗi người ở bước kế tiếp.",
                "§7Chưa có tiền nào bị trừ ở bước này."
        ));
        inventory.setItem(11, menuItem(
                Material.LIME_CONCRETE,
                "§a§lĐỒNG Ý & NHẬP TIỀN",
                "§7Chấp nhận chọn chế độ Money Bet.",
                "§7Mở biểu mẫu nhập số tiền cược."
        ));
        inventory.setItem(15, menuItem(
                Material.RED_CONCRETE,
                "§c§lQUAY LẠI",
                "§7Quay lại cấu hình mà chưa gửi lời mời."
        ));
        player.openInventory(inventory);
    }

    private void openDuelConfirmationMenu(
            Player player,
            Player target,
            DuelMenuConfiguration configuration
    ) {
        if (!target.isOnline()) {
            player.sendMessage("§cNgười chơi đã ngoại tuyến.");
            openPlayerSelectionMenu(player, 0);
            return;
        }
        if (configuration.mode == DuelMode.MONEY_BET
                && (configuration.bet == null || configuration.bet.isZero())) {
            openBetConfirmationMenu(player, target, configuration);
            return;
        }

        DuelMenuHolder holder = new DuelMenuHolder(
                player.getUniqueId(), DuelMenuPage.DUEL_CONFIRM, 0,
                List.of(), configuration, null
        );
        Inventory inventory = Bukkit.createInventory(
                holder, 27, "§8Duel §7» §eXác nhận thông tin"
        );
        holder.setInventory(inventory);
        fillMenu(inventory);
        inventory.setItem(13, menuItem(
                Material.WRITABLE_BOOK,
                "§6§lTHÔNG TIN TRẬN DUEL",
                "§7Người thách đấu: §f" + player.getName(),
                "§7Đối thủ: §f" + target.getName(),
                "§7Map: §e" + configuration.arena.label,
                "§7Chế độ: §e" + configuration.mode.label,
                "§7Số round: §e" + configuration.roundsToWin,
                configuration.mode == DuelMode.MONEY_BET
                        ? "§7Cược mỗi người: §6" + MoneyFormatter.format(configuration.bet)
                        : "§7Tiền cược: §aKhông có",
                "§7Sau khi xác nhận, đối thủ sẽ nhận lời mời chat.",
                "§7Đối thủ cần dùng §f/duel accept §7để vào trận."
        ));
        inventory.setItem(11, menuItem(
                Material.LIME_CONCRETE,
                "§a§lXÁC NHẬN & GỬI LỜI MỜI",
                "§7Đây là lần xác nhận cuối của bạn.",
                "§7Chưa trừ tiền cho đến khi đối thủ chấp nhận."
        ));
        inventory.setItem(15, menuItem(
                Material.ARROW,
                "§eQUAY LẠI CẤU HÌNH",
                "§7Thay đổi map, chế độ hoặc số round."
        ));
        player.openInventory(inventory);
    }

    private void openInvitationMenu(Player target, Invitation invitation) {
        target.closeInventory();
        Player challenger = Bukkit.getPlayer(invitation.challengerId);
        if (challenger == null || !challenger.isOnline()) {
            invitationsByTarget.remove(target.getUniqueId());
            target.sendMessage("§cNgười thách đấu đã ngoại tuyến.");
            return;
        }
        DuelMenuHolder holder = new DuelMenuHolder(
                target.getUniqueId(), DuelMenuPage.INVITATION, 0,
                List.of(), null, invitation
        );
        Inventory inventory = Bukkit.createInventory(
                holder, 27, "§8Duel §7» §6Lời mời mới"
        );
        holder.setInventory(inventory);
        fillMenu(inventory);
        inventory.setItem(13, menuItem(
                Material.WRITABLE_BOOK,
                "§6§lLỜI MỜI DUEL",
                "§7Người mời: §f" + invitation.challengerName,
                "§7Bản đồ: §e" + invitation.arena.label,
                "§7Số round: §e" + invitation.roundsToWin,
                "§7Chế độ: §e" + invitation.mode.label,
                invitation.mode == DuelMode.MONEY_BET
                        ? "§7Cược mỗi người: §6" + MoneyFormatter.format(invitation.bet)
                        : "§7Không cược tiền.",
                "§7Hết hạn sau tối đa 60 giây."
        ));
        inventory.setItem(11, menuItem(
                Material.LIME_CONCRETE, "§a§lCHẤP NHẬN", "§7Bắt đầu trận Duel."
        ));
        inventory.setItem(15, menuItem(
                Material.RED_CONCRETE, "§c§lTỪ CHỐI", "§7Từ chối lời mời này."
        ));
        target.openInventory(inventory);
    }

    private void sendInvitation(
            Player challenger,
            Player target,
            ArenaType arena,
            int rounds,
            DuelMode mode,
            Money bet
    ) {
        String invalidReason = validateChallenge(challenger, target);
        if (invalidReason != null) {
            challenger.sendMessage(invalidReason);
            return;
        }
        if (!DuelInvitePreferenceAccess.isEnabled(target.getUniqueId())) {
            challenger.sendMessage("§cNgười chơi này đã tắt nhận lời mời Duel trong /setting.");
            return;
        }
        if (mode == DuelMode.MONEY_BET && (bet == null || bet.isZero())) {
            challenger.sendMessage("§cTiền cược phải lớn hơn 0.");
            return;
        }
        if (mode == DuelMode.MONEY_BET
                && !store.hasEnoughBalance(challenger.getUniqueId(), bet)) {
            challenger.sendMessage("§cBạn không đủ tiền để đặt cược "
                    + MoneyFormatter.format(bet) + "§c.");
            return;
        }
        Invitation invitation = new Invitation(
                challenger.getUniqueId(), challenger.getName(),
                target.getUniqueId(), target.getName(),
                arena, rounds, mode,
                mode == DuelMode.MONEY_BET ? bet : Money.ZERO,
                System.currentTimeMillis() + 60_000L
        );
        invitationsByTarget.put(target.getUniqueId(), invitation);
        challenger.closeInventory();
        challenger.sendMessage("§aĐã gửi lời mời Duel đến §f" + target.getName() + "§a.");
        target.sendMessage("§6§l========== LỜI MỜI DUEL ==========");
        sendInvitationDetails(target, invitation);
        target.sendMessage("§eDùng §f/duel accept §eđể chấp nhận hoặc §f/duel deny §eđể từ chối.");
        target.sendMessage("§7Lời mời hết hạn sau 60 giây. Chưa ai bị trừ tiền.");
    }

    private void sendInvitationDetails(Player viewer, Invitation invitation) {
        viewer.sendMessage("§7Người mời: §f" + invitation.challengerName);
        viewer.sendMessage("§7Map: §e" + invitation.arena.label);
        viewer.sendMessage("§7Chế độ: §e" + invitation.mode.label);
        viewer.sendMessage("§7Số round: §e" + invitation.roundsToWin);
        viewer.sendMessage(invitation.mode == DuelMode.MONEY_BET
                ? "§7Cược mỗi người: §6" + MoneyFormatter.format(invitation.bet)
                : "§7Tiền cược: §aKhông có");
    }

    private String validateChallenge(Player challenger, Player target) {
        if (target == null || !target.isOnline()) {
            return "§cNgười chơi đó không trực tuyến.";
        }
        if (target.getUniqueId().equals(challenger.getUniqueId())) {
            return "§cBạn không thể thách đấu chính mình.";
        }
        if (!DuelInvitePreferenceAccess.isEnabled(target.getUniqueId())) {
            return "§cNgười chơi này đã tắt nhận lời mời Duel trong /setting.";
        }
        if (isBusy(challenger) || isBusy(target)) {
            return "§cBạn hoặc đối thủ đang ở trong một trận Duel khác.";
        }
        if (store.hasRecovery(challenger.getUniqueId())
                || store.hasRecovery(target.getUniqueId())) {
            return "§cMột trong hai người đang có dữ liệu Duel cần khôi phục.";
        }
        if (invitationsByTarget.containsKey(target.getUniqueId())) {
            return "§cNgười chơi này đang có một lời mời Duel chờ xử lý.";
        }
        return null;
    }

    private void fillMenu(Inventory inventory) {
        ItemStack filler = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§r", " ");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }
    }

    private ItemStack menuItem(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDuelMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof DuelMenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }

        switch (holder.page) {
            case PLAYER_SELECT -> {
                if (slot == 49) {
                    player.closeInventory();
                } else if (slot == 45 && holder.pageIndex > 0) {
                    openPlayerSelectionMenu(player, holder.pageIndex - 1);
                } else if (slot == 53) {
                    openPlayerSelectionMenu(player, holder.pageIndex + 1);
                } else if (slot >= 0 && slot <= 44 && slot != 4) {
                    int choiceIndex = slot < 4 ? slot : slot - 1;
                    if (choiceIndex >= holder.playerChoices.size()) return;
                    Player target = Bukkit.getPlayer(holder.playerChoices.get(choiceIndex));
                    if (target == null || !target.isOnline()) {
                        player.sendMessage("§cNgười chơi đã ngoại tuyến. Hãy chọn người khác.");
                        openPlayerSelectionMenu(player, holder.pageIndex);
                        return;
                    }
                    String reason = validateChallenge(player, target);
                    if (reason != null) {
                        player.sendMessage(reason);
                        openPlayerSelectionMenu(player, holder.pageIndex);
                        return;
                    }
                    openConfigurationMenu(
                            player, target,
                            new DuelMenuConfiguration(target.getUniqueId())
                    );
                }
            }
            case CONFIGURE -> handleConfigurationClick(player, holder, slot);
            case BET_CONFIRM -> {
                if (slot == 11 && holder.configuration != null) {
                    openBetInput(player, holder.configuration);
                } else if (slot == 15 && holder.configuration != null) {
                    Player target = Bukkit.getPlayer(holder.configuration.targetId);
                    if (target != null && target.isOnline()) {
                        openConfigurationMenu(player, target, holder.configuration);
                    } else {
                        openPlayerSelectionMenu(player, 0);
                    }
                }
            }
            case DUEL_CONFIRM -> {
                if (slot == 11 && holder.configuration != null) {
                    sendInvitationFromConfirmation(player, holder.configuration);
                } else if (slot == 15 && holder.configuration != null) {
                    Player target = Bukkit.getPlayer(holder.configuration.targetId);
                    if (target != null && target.isOnline()) {
                        openConfigurationMenu(player, target, holder.configuration);
                    } else {
                        openPlayerSelectionMenu(player, 0);
                    }
                }
            }
            case INVITATION -> {
                if (slot == 11) {
                    acceptInvite(player);
                } else if (slot == 15) {
                    denyInvite(player);
                    player.closeInventory();
                }
            }
        }
    }

    private void handleConfigurationClick(
            Player player,
            DuelMenuHolder holder,
            int slot
    ) {
        DuelMenuConfiguration config = holder.configuration;
        if (config == null) {
            player.closeInventory();
            return;
        }
        Player target = Bukkit.getPlayer(config.targetId);
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        if (slot == 45) {
            openPlayerSelectionMenu(player, 0);
            return;
        }
        if (slot == 10) config.arena = ArenaType.DESERT;
        else if (slot == 12) config.arena = ArenaType.PLAINS;
        else if (slot == 18) config.roundsToWin = Math.max(1, config.roundsToWin - 1);
        else if (slot == 26) config.roundsToWin = Math.min(10, config.roundsToWin + 1);
        else if (slot == 28) config.mode = DuelMode.DROP_ITEMS;
        else if (slot == 30) {
            config.mode = DuelMode.MONEY_BET;
            if (target == null || !target.isOnline()) {
                player.sendMessage("§cNgười chơi đã ngoại tuyến.");
                openPlayerSelectionMenu(player, 0);
                return;
            }
            openBetConfirmationMenu(player, target, config);
            return;
        } else if (slot == 49) {
            if (target == null || !target.isOnline()) {
                player.sendMessage("§cNgười chơi đã ngoại tuyến.");
                openPlayerSelectionMenu(player, 0);
                return;
            }
            openDuelConfirmationMenu(player, target, config);
            return;
        }

        if (target == null || !target.isOnline()) {
            player.sendMessage("§cNgười chơi đã ngoại tuyến.");
            openPlayerSelectionMenu(player, 0);
            return;
        }
        openConfigurationMenu(player, target, config);
    }

    private void sendInvitationFromConfirmation(
            Player challenger,
            DuelMenuConfiguration configuration
    ) {
        Player target = Bukkit.getPlayer(configuration.targetId);
        if (target == null || !target.isOnline()) {
            challenger.sendMessage("§cNgười chơi đã ngoại tuyến.");
            openPlayerSelectionMenu(challenger, 0);
            return;
        }
        Money bet = configuration.mode == DuelMode.MONEY_BET
                ? configuration.bet
                : Money.ZERO;
        sendInvitation(
                challenger,
                target,
                configuration.arena,
                configuration.roundsToWin,
                configuration.mode,
                bet
        );
    }

    private void openBetInput(
            Player player,
            DuelMenuConfiguration configuration
    ) {
        Player target = Bukkit.getPlayer(configuration.targetId);
        if (target == null || !target.isOnline()) {
            player.sendMessage("§cNgười chơi đã ngoại tuyến.");
            openPlayerSelectionMenu(player, 0);
            return;
        }
        boolean opened = betInput.open(
                player,
                amount -> {
                    if (!player.isOnline()) return;
                    configuration.bet = amount;
                    player.sendMessage("§aĐã nhập tiền cược: §6"
                            + MoneyFormatter.format(amount)
                            + " §acho mỗi người.");
                    Player currentTarget = Bukkit.getPlayer(configuration.targetId);
                    if (currentTarget != null && currentTarget.isOnline()) {
                        openDuelConfirmationMenu(player, currentTarget, configuration);
                    } else {
                        player.sendMessage("§cĐối thủ đã ngoại tuyến.");
                        openPlayerSelectionMenu(player, 0);
                    }
                },
                () -> {
                    if (!player.isOnline()) return;
                    Player currentTarget = Bukkit.getPlayer(configuration.targetId);
                    if (currentTarget != null && currentTarget.isOnline()) {
                        openConfigurationMenu(player, currentTarget, configuration);
                    }
                }
        );
        if (!opened) {
            openConfigurationMenu(player, target, configuration);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDuelMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof DuelMenuHolder) {
            event.setCancelled(true);
        }
    }

    private void acceptInvite(Player target) {
        Invitation invitation = invitationsByTarget.get(target.getUniqueId());
        if (invitation == null || invitation.expiresAtMillis < System.currentTimeMillis()) {
            invitationsByTarget.remove(target.getUniqueId());
            target.sendMessage("§cBạn không có lời mời Duel còn hiệu lực.");
            return;
        }
        target.closeInventory();
        if (!DuelInvitePreferenceAccess.isEnabled(target.getUniqueId())) {
            invitationsByTarget.remove(target.getUniqueId());
            target.sendMessage("§cBạn đã tắt nhận lời mời Duel. Lời mời này đã bị hủy.");
            Player challenger = Bukkit.getPlayer(invitation.challengerId);
            if (challenger != null) {
                challenger.sendMessage("§cLời mời Duel bị hủy vì đối thủ đã tắt nhận lời mời.");
            }
            return;
        }

        Player challenger = Bukkit.getPlayer(invitation.challengerId);
        if (challenger == null || !challenger.isOnline()) {
            invitationsByTarget.remove(target.getUniqueId());
            target.sendMessage("§cNgười thách đấu đã ngoại tuyến.");
            return;
        }
        if (isBusy(target) || isBusy(challenger)
                || store.hasRecovery(target.getUniqueId())
                || store.hasRecovery(challenger.getUniqueId())) {
            invitationsByTarget.remove(target.getUniqueId());
            target.sendMessage("§cMột trong hai người đang tham gia trận đấu khác hoặc cần khôi phục Duel.");
            challenger.sendMessage("§cLời mời Duel đã bị hủy vì người chơi đang bận.");
            return;
        }
        if (matchesByArena.containsKey(invitation.arena)) {
            invitationsByTarget.remove(target.getUniqueId());
            target.sendMessage("§cBản đồ này đang có trận đấu. Hãy yêu cầu gửi lời mời khác.");
            challenger.sendMessage("§cBản đồ đã được người khác sử dụng. Duel chưa bắt đầu.");
            return;
        }

        try {
            World arenaWorld = getArenaWorld(invitation.arena);
            String matchId = UUID.randomUUID().toString();
            PlayerSnapshot firstSnapshot = PlayerSnapshot.capture(challenger);
            PlayerSnapshot secondSnapshot = PlayerSnapshot.capture(target);
            Match match = new Match(
                    matchId,
                    invitation.arena,
                    arenaWorld,
                    challenger.getUniqueId(),
                    challenger.getName(),
                    target.getUniqueId(),
                    target.getName(),
                    invitation.roundsToWin,
                    invitation.mode,
                    invitation.bet,
                    firstSnapshot,
                    secondSnapshot
            );

            // The wager is debited only now: after /duel accept, in the same
            // SQLite transaction that creates the durable match and snapshots.
            store.createMatch(match);
            invitationsByTarget.remove(target.getUniqueId(), invitation);
            matchesByPlayer.put(challenger.getUniqueId(), match);
            matchesByPlayer.put(target.getUniqueId(), match);
            matchesByArena.put(invitation.arena, match);
            prepareArena(match);

            if (!match.finished) {
                challenger.sendMessage("§aBạn đã chấp nhận Duel. Chuẩn bị trong 10 giây.");
                target.sendMessage("§aBạn đã chấp nhận Duel. Chuẩn bị trong 10 giây.");
                announce(match, "§7Map: §e" + invitation.arena.label
                        + " §8• §7Chế độ: §e" + invitation.mode.label
                        + " §8• §7Round: §e" + invitation.roundsToWin);
            }
        } catch (RuntimeException exception) {
            invitationsByTarget.remove(target.getUniqueId(), invitation);
            plugin.getLogger().warning("Could not start Duel: " + exception.getMessage());
            challenger.sendMessage("§cKhông thể bắt đầu Duel: " + safeMessage(exception));
            target.sendMessage("§cKhông thể bắt đầu Duel: " + safeMessage(exception));
        }
    }

    private void denyInvite(Player target) {
        Invitation invitation = invitationsByTarget.remove(target.getUniqueId());
        if (invitation == null) {
            target.sendMessage("§cBạn không có lời mời Duel nào.");
            return;
        }
        target.sendMessage("§eBạn đã từ chối lời mời Duel.");
        Player challenger = Bukkit.getPlayer(invitation.challengerId);
        if (challenger != null) {
            challenger.sendMessage("§c" + target.getName() + " đã từ chối lời mời Duel.");
        }
    }

    private void prepareArena(Match match) {
        World world = match.world;
        WorldBorder border = world.getWorldBorder();
        border.setCenter(0.0, 0.0);
        border.setSize(ARENA_SIZE);
        // The border shrinks over ten minutes; players caught outside it must take damage.
        border.setDamageAmount(0.2);
        border.setDamageBuffer(0.0);
        border.setWarningDistance(3);
        border.setWarningTime(5);
        world.setTime(6000L);
        world.setStorm(false);
        world.setThundering(false);
        world.setPVP(true);
        world.setGameRule(org.bukkit.GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(org.bukkit.GameRule.DO_DAYLIGHT_CYCLE, false);
        clearArenaEntities(world);

        Player first = Bukkit.getPlayer(match.playerA);
        Player second = Bukkit.getPlayer(match.playerB);
        if (first == null || second == null) {
            abortMatch(match, "Một người chơi đã rời máy chủ.");
            return;
        }

        first.setGameMode(GameMode.SURVIVAL);
        second.setGameMode(GameMode.SURVIVAL);
        first.setFallDistance(0.0f);
        second.setFallDistance(0.0f);
        boolean firstMoved = internalTeleport(first, spawnFor(match, true));
        boolean secondMoved = internalTeleport(second, spawnFor(match, false));
        if (!firstMoved || !secondMoved) {
            abortMatch(match, "Không thể dịch chuyển một người chơi vào đấu trường.");
            return;
        }
        resetCombatVitals(first);
        resetCombatVitals(second);
        beginPreparation(match);
    }

    private void beginPreparation(Match match) {
        match.preparing = true;
        match.preparationSeconds = 10;
        showMatchTitle(match, "§6§lDUEL", "§eChuẩn bị: 10 giây", 0, 25, 0);
        match.preparationTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    if (match.finished || !match.preparing) {
                        if (match.preparationTask != null) {
                            match.preparationTask.cancel();
                            match.preparationTask = null;
                        }
                        return;
                    }
                    if (match.preparationSeconds > 0) {
                        showMatchTitle(
                                match,
                                "§6§lDUEL",
                                "§eBắt đầu sau §f" + match.preparationSeconds + "§e giây",
                                0, 25, 0
                        );
                        match.preparationSeconds--;
                        return;
                    }

                    match.preparing = false;
                    match.world.getWorldBorder().changeSize(
                            6.0,
                            BORDER_SHRINK_SECONDS * 20L
                    );
                    if (match.preparationTask != null) {
                        match.preparationTask.cancel();
                        match.preparationTask = null;
                    }
                    showMatchTitle(match, "§a§lBẮT ĐẦU!", "§fChiến đấu!", 0, 50, 10);
                    announce(match, "§a§lDUEL BẮT ĐẦU! §7Đánh bại đối thủ để giành điểm.");
                },
                0L,
                20L
        );
    }

    private void showMatchTitle(
            Match match,
            String title,
            String subtitle,
            int fadeIn,
            int stay,
            int fadeOut
    ) {
        Player first = Bukkit.getPlayer(match.playerA);
        Player second = Bukkit.getPlayer(match.playerB);
        if (first != null && first.isOnline()) {
            first.sendTitle(title, subtitle, fadeIn, stay, fadeOut);
        }
        if (second != null && second.isOnline()) {
            second.sendTitle(title, subtitle, fadeIn, stay, fadeOut);
        }
    }

    private World getArenaWorld(ArenaType arena) {
        String worldName = arena.worldName;
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            world = new WorldCreator(worldName)
                    .environment(World.Environment.NORMAL)
                    .generator(new DuelArenaChunkGenerator(arena == ArenaType.DESERT))
                    .createWorld();
        }
        if (world == null) {
            throw new IllegalStateException("Không thể tạo world Duel: " + worldName);
        }

        buildArena(world, arena);
        return world;
    }

    private void buildArena(World world, ArenaType arena) {
        // Force-generate only the 100x100 duel area. The custom generator
        // creates one fixed surface level and disables caves/structures.
        for (int chunkX = -4; chunkX <= 3; chunkX++) {
            for (int chunkZ = -4; chunkZ <= 3; chunkZ++) {
                world.getChunkAt(chunkX, chunkZ);
            }
        }

        Material expectedSurface = arena == ArenaType.DESERT
                ? Material.SAND
                : Material.GRASS_BLOCK;
        if (world.getBlockAt(0, DuelArenaChunkGenerator.SURFACE_Y, 0).getType()
                != expectedSurface) {
            throw new IllegalStateException(
                    "Duel world " + world.getName()
                            + " does not use the expected flat arena generator. "
                            + "Use the new *_flat_v2 arena world names."
            );
        }

        world.getWorldBorder().setCenter(0.0, 0.0);
        world.getWorldBorder().setSize(ARENA_SIZE);
        world.setSpawnLocation(
                0,
                DuelArenaChunkGenerator.SURFACE_Y + 1,
                0
        );
    }

    private Location spawnFor(Match match, boolean first) {
        return new Location(
                match.world,
                first ? -24.5 : 24.5,
                DuelArenaChunkGenerator.SURFACE_Y + 1.0,
                0.5,
                first ? -90.0f : 90.0f,
                0.0f
        );
    }

    private void resolveRound(Match match) {
        if (match.finished || match.roundDeaths.isEmpty()) {
            return;
        }

        Set<UUID> deaths = new HashSet<>(match.roundDeaths);
        match.roundDeaths.clear();
        match.completedRounds++;

        if (deaths.size() >= 2) {
            announce(match, "§eVán " + match.completedRounds + " hòa vì cả hai cùng bị hạ.");
        } else {
            UUID loser = deaths.iterator().next();
            UUID winner = match.other(loser);
            if (winner == null) {
                abortMatch(match, "Không xác định được người thắng ván.");
                return;
            }
            match.roundWins.merge(winner, 1, Integer::sum);
            announce(match, "§a" + match.nameOf(winner) + " §7thắng ván "
                    + match.completedRounds + "/" + match.roundsToWin + "! Điểm: §e"
                    + match.roundWins.get(match.playerA) + "§7–§e"
                    + match.roundWins.get(match.playerB));
        }

        if (match.completedRounds >= match.roundsToWin) {
            int winsA = match.roundWins.getOrDefault(match.playerA, 0);
            int winsB = match.roundWins.getOrDefault(match.playerB, 0);
            if (winsA == winsB) {
                finishDraw(match);
            } else {
                UUID winner = winsA > winsB ? match.playerA : match.playerB;
                finishMatch(match, winner, "Kết quả cuối loạt: " + winsA + "–" + winsB
                        + ". Người thắng có nhiều điểm hơn sau "
                        + match.roundsToWin + " ván.");
            }
            return;
        }

        match.intermissionSpectators.addAll(deaths);
        match.roundResetPending = true;
        final long intermissionSeconds = 10L;
        match.roundResetAtMillis = System.currentTimeMillis()
                + intermissionSeconds * 1_000L;

        for (UUID playerId : match.intermissionSpectators) {
            Bukkit.getScheduler().runTask(plugin,
                    () -> setIntermissionSpectator(match, playerId));
        }

        announce(match, "§eVán tiếp theo bắt đầu sau " + intermissionSeconds
                + " giây. Người thua ván này sẽ ở Spectator trong thời gian chờ.");
        scheduleRoundReset(match);
    }

    private void setIntermissionSpectator(Match match, UUID playerId) {
        if (match.finished || !match.roundResetPending
                || !match.intermissionSpectators.contains(playerId)) {
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()
                || player.isDead() || player.getHealth() <= 0.0) {
            return;
        }
        // Guarantee a full ten-second Spectator interval from the moment
        // this participant actually enters Spectator mode.
        match.roundResetAtMillis = Math.max(
                match.roundResetAtMillis,
                System.currentTimeMillis() + 10_000L
        );
        player.setGameMode(GameMode.SPECTATOR);
        player.sendMessage("§7Bạn đã thua ván này. Spectator trong 10 giây trước ván kế tiếp.");
        scheduleRoundReset(match);
    }

    private void scheduleRoundReset(Match match) {
        if (match.finished || !match.roundResetPending) {
            return;
        }
        if (match.roundResetTask != null) {
            match.roundResetTask.cancel();
            match.roundResetTask = null;
        }
        long remainingMillis = Math.max(0L,
                match.roundResetAtMillis - System.currentTimeMillis());
        long ticks = Math.max(1L, (remainingMillis + 49L) / 50L);
        match.roundResetTask = Bukkit.getScheduler().runTaskLater(
                plugin,
                () -> {
                    match.roundResetTask = null;
                    resetRound(match);
                },
                ticks
        );
    }

    private void resetRound(Match match) {
        if (match.finished || !match.roundResetPending) {
            return;
        }
        if (System.currentTimeMillis() < match.roundResetAtMillis) {
            scheduleRoundReset(match);
            return;
        }

        Player first = Bukkit.getPlayer(match.playerA);
        Player second = Bukkit.getPlayer(match.playerB);
        if (first == null || second == null) {
            UUID winner = first == null ? match.playerB : match.playerA;
            finishMatch(match, winner, "Đối thủ đã rời máy chủ.");
            return;
        }
        // A participant must click Respawn first. Their respawn handler will
        // retry this method after the 10-second intermission has elapsed.
        if (first.isDead() || second.isDead()
                || first.getHealth() <= 0.0 || second.getHealth() <= 0.0) {
            return;
        }

        match.roundResetPending = false;
        match.roundResetAtMillis = 0L;
        match.intermissionSpectators.clear();
        if (match.roundResetTask != null) {
            match.roundResetTask.cancel();
            match.roundResetTask = null;
        }

        first.setGameMode(GameMode.SURVIVAL);
        second.setGameMode(GameMode.SURVIVAL);
        boolean firstMoved = internalTeleport(first, spawnFor(match, true));
        boolean secondMoved = internalTeleport(second, spawnFor(match, false));
        if (!firstMoved || !secondMoved) {
            abortMatch(match, "Không thể bắt đầu ván tiếp theo.");
            return;
        }
        resetCombatVitals(first);
        resetCombatVitals(second);
        announce(match, "§aVán " + (match.completedRounds + 1)
                + " bắt đầu! Tỷ số hiện tại: §e"
                + match.roundWins.getOrDefault(match.playerA, 0) + "§7–§e"
                + match.roundWins.getOrDefault(match.playerB, 0));
    }

    private void resetCombatVitals(Player player) {
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
    }

    private void cancelPreparation(Match match) {
        if (match.preparationTask != null) {
            match.preparationTask.cancel();
            match.preparationTask = null;
        }
    }

    private void finishDraw(Match match) {
        if (match.finished) {
            return;
        }
        if (match.roundResetTask != null) {
            match.roundResetTask.cancel();
            match.roundResetTask = null;
        }
        match.roundResetPending = false;
        match.intermissionSpectators.clear();
        match.finished = true;
        match.preparing = false;
        cancelPreparation(match);
        match.world.getWorldBorder().setSize(ARENA_SIZE);
        showMatchTitle(match, "§e§lDUEL HÒA", "§7Hai người có số điểm bằng nhau.", 5, 80, 10);

        if (match.mode == DuelMode.MONEY_BET) {
            try {
                store.settleMoneyMatch(match, null);
            } catch (RuntimeException settlementError) {
                plugin.getLogger().severe("Duel draw refund failed for " + match.id
                        + ": " + settlementError.getMessage());
                store.abortOneMatch(match);
                restorePlayer(match, match.playerA, true);
                restorePlayer(match, match.playerB, true);
                removeRuntimeMatch(match);
                announce(match, "§cDuel hòa nhưng hoàn tiền gặp lỗi. Dữ liệu khôi phục vẫn được giữ.");
                return;
            }
            restorePlayer(match, match.playerA, true);
            restorePlayer(match, match.playerB, true);
        } else {
            store.setState(match.id, "FINISHED");
            restorePlayer(match, match.playerA, false);
            restorePlayer(match, match.playerB, false);
        }

        removeRuntimeMatch(match);
        announce(match, "§e§lDUEL HÒA §8• §7Hai người thắng số round bằng nhau. Không ai mất đồ.");
    }

    private void finishMatch(Match match, UUID winnerId, String reason) {
        if (match.finished) {
            return;
        }
        if (match.roundResetTask != null) {
            match.roundResetTask.cancel();
            match.roundResetTask = null;
        }
        match.roundResetPending = false;
        match.intermissionSpectators.clear();
        match.finished = true;
        match.preparing = false;
        cancelPreparation(match);
        match.winnerId = winnerId;
        match.world.getWorldBorder().setSize(ARENA_SIZE);
        showMatchTitle(
                match,
                "§6§lDUEL KẾT THÚC",
                "§a" + match.nameOf(winnerId) + " §7chiến thắng!",
                5, 100, 15
        );

        Player winner = Bukkit.getPlayer(winnerId);
        Player loser = Bukkit.getPlayer(match.other(winnerId));

        if (match.mode == DuelMode.MONEY_BET) {
            try {
                store.settleMoneyMatch(match, winnerId);
            } catch (RuntimeException settlementError) {
                plugin.getLogger().severe("Duel settlement failed for " + match.id
                        + ": " + settlementError.getMessage());
                store.abortOneMatch(match);
                restorePlayer(match, match.playerA, true);
                restorePlayer(match, match.playerB, true);
                removeRuntimeMatch(match);
                announce(match, "§cDuel bị hủy do lỗi thanh toán. Tiền cược đã được hoàn lại.");
                return;
            }
            restorePlayer(match, match.playerA, true);
            restorePlayer(match, match.playerB, true);
            removeRuntimeMatch(match);
            announceResult(match, winnerId, reason, match.mode);
            return;
        }

        if (loser != null) {
            dropPlayerInventory(loser);
            if (!loser.isDead() && loser.getHealth() > 0.0) {
                loser.setHealth(0.0);
            }
        }
        store.setState(match.id, "POSTGAME");
        matchesByPlayer.remove(match.playerA);
        matchesByPlayer.remove(match.playerB);
        PostGame postGame = new PostGame(match, winnerId);
        postGames.put(match.playerA, postGame);
        postGames.put(match.playerB, postGame);
        announceResult(match, winnerId, reason, match.mode);

    }

    private void announceResult(
            Match match,
            UUID winnerId,
            String reason,
            DuelMode mode
    ) {
        String text = "§6§lDUEL KẾT THÚC §8• §a" + match.nameOf(winnerId)
                + " §7chiến thắng. §8(" + reason + ")";
        announce(match, text);
        if (mode == DuelMode.DROP_ITEMS) {
            announce(match, "§eNgười thắng được nhặt đồ; người thua ở Spectator và có thể dùng /leavefight. Khi người thắng dùng /leavefight, giai đoạn này kết thúc.");
        }
    }

    private void dropPlayerInventory(Player loser) {
        Location location = loser.getLocation();
        for (ItemStack item : loser.getInventory().getStorageContents()) {
            dropStack(location, item);
        }
        for (ItemStack item : loser.getInventory().getArmorContents()) {
            dropStack(location, item);
        }
        dropStack(location, loser.getInventory().getItemInOffHand());
        loser.getInventory().clear();
        loser.getInventory().setArmorContents(new ItemStack[4]);
        loser.getInventory().setItemInOffHand(null);
    }

    private void dropStack(Location location, ItemStack item) {
        if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
            location.getWorld().dropItemNaturally(location, item.clone());
        }
    }

    private void abortMatch(Match match, String reason) {
        if (match.finished) {
            return;
        }
        if (match.roundResetTask != null) {
            match.roundResetTask.cancel();
            match.roundResetTask = null;
        }
        match.roundResetPending = false;
        match.intermissionSpectators.clear();
        match.finished = true;
        match.preparing = false;
        cancelPreparation(match);
        showMatchTitle(match, "§c§lDUEL ĐÃ HỦY", "§7" + reason, 5, 80, 10);
        store.abortOneMatch(match);
        restorePlayer(match, match.playerA, true);
        restorePlayer(match, match.playerB, true);
        removeRuntimeMatch(match);
        announce(match, "§cDuel đã bị hủy: " + reason + "§7 Tiền cược (nếu có) đã được hoàn lại.");
    }

    private boolean leaveFight(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return true;
        }

        PostGame postGame = postGames.get(player.getUniqueId());
        if (postGame != null && !postGame.closed) {
            if (player.getUniqueId().equals(postGame.winnerId)) {
                endPostGame(postGame, "§eNgười thắng đã kết thúc thời gian nhặt đồ.");
                player.sendMessage("§aBạn đã kết thúc giai đoạn nhặt đồ và rời đấu trường Duel.");
            } else {
                exitPostGamePlayer(postGame, player);
                player.sendMessage("§aBạn đã rời đấu trường Duel.");
            }
            return true;
        }

        Match match = matchesByPlayer.get(player.getUniqueId());
        if (match == null || match.finished) {
            player.sendMessage("§cBạn hiện không ở trong trận Duel hoặc giai đoạn nhận đồ.");
            return true;
        }
        UUID winner = match.other(player.getUniqueId());
        finishMatch(match, winner, player.getName() + " đã đầu hàng bằng /leavefight.");
        player.sendMessage("§cBạn đã đầu hàng trận Duel.");
        return true;
    }

    private void exitPostGamePlayer(PostGame postGame, Player player) {
        UUID playerId = player.getUniqueId();
        if (playerId.equals(postGame.winnerId)) {
            endPostGame(postGame, "§eNgười thắng đã kết thúc thời gian nhặt đồ.");
            return;
        }
        if (postGame.left.add(playerId)) {
            restorePlayer(postGame.match, playerId, false);
            postGames.remove(playerId);
        }
    }

    private void endPostGame(PostGame postGame, String message) {
        if (postGame.closed) {
            return;
        }
        postGame.closed = true;
        if (postGame.task != null) {
            postGame.task.cancel();
        }
        Match match = postGame.match;
        for (UUID id : List.of(match.playerA, match.playerB)) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline() && !postGame.left.contains(id)) {
                if (message != null) {
                    player.sendMessage(message);
                }
                restorePlayer(match, id, false);
            }
            postGames.remove(id);
        }
        store.setState(match.id, "FINISHED");
        removeRuntimeMatch(match);
    }

    private void removeRuntimeMatch(Match match) {
        matchesByPlayer.remove(match.playerA);
        matchesByPlayer.remove(match.playerB);
        matchesByArena.remove(match.arena);
        clearArenaEntities(match.world);
        match.world.getWorldBorder().setCenter(0.0, 0.0);
        match.world.getWorldBorder().setSize(ARENA_SIZE);
    }

    private void restorePlayer(Match match, UUID playerId, boolean restoreInventory) {
        Player player = Bukkit.getPlayer(playerId);
        PlayerSnapshot snapshot = match.snapshotOf(playerId);
        if (player == null || snapshot == null || !player.isOnline()) {
            // Keep the durable recovery row. It will be restored on the next join.
            return;
        }
        if (player.isDead() || player.getHealth() <= 0.0) {
            // Bukkit cannot safely restore health/location while the player is
            // still on the death screen. Retain the SQLite row until respawn.
            pendingRespawnRestores.put(
                    playerId,
                    new PendingRestore(snapshot, restoreInventory)
            );
            return;
        }
        applyRestore(player, playerId, snapshot, restoreInventory);
    }

    private void applyRestore(
            Player player,
            UUID playerId,
            PlayerSnapshot snapshot,
            boolean restoreInventory
    ) {
        internalTeleports.add(playerId);
        try {
            snapshot.restore(player, restoreInventory);
            store.deleteRecovery(playerId);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not restore Duel state for " + player.getName()
                            + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể khôi phục trạng thái Duel. Dữ liệu phục hồi vẫn được giữ lại.");
        } finally {
            internalTeleports.remove(playerId);
        }
    }

    private boolean internalTeleport(Player player, Location location) {
        internalTeleports.add(player.getUniqueId());
        try {
            return player.teleport(location, PlayerTeleportEvent.TeleportCause.PLUGIN);
        } finally {
            internalTeleports.remove(player.getUniqueId());
        }
    }

    private void announce(Match match, String message) {
        Player first = Bukkit.getPlayer(match.playerA);
        Player second = Bukkit.getPlayer(match.playerB);
        if (first != null) first.sendMessage(message);
        if (second != null && (first == null || !second.getUniqueId().equals(first.getUniqueId()))) {
            second.sendMessage(message);
        }
    }

    private boolean isBusy(Player player) {
        return matchesByPlayer.containsKey(player.getUniqueId())
                || postGames.containsKey(player.getUniqueId());
    }

    private boolean isArenaWorld(World world) {
        return world != null && (world.getName().equals(ArenaType.DESERT.worldName)
                || world.getName().equals(ArenaType.PLAINS.worldName));
    }

    private Match matchInWorld(World world) {
        for (Match match : matchesByArena.values()) {
            if (match.world.equals(world)) return match;
        }
        return null;
    }

    private void clearArenaEntities(World world) {
        for (Entity entity : world.getEntities()) {
            if (!(entity instanceof Player)) {
                entity.remove();
            }
        }
    }

    private void expireInvitations() {
        long now = System.currentTimeMillis();
        invitationsByTarget.entrySet().removeIf(entry -> {
            Invitation invitation = entry.getValue();
            if (invitation.expiresAtMillis > now) return false;
            Player target = Bukkit.getPlayer(entry.getKey());
            if (target != null) {
                target.sendMessage("§7Lời mời Duel đã hết hạn.");
                if (target.getOpenInventory().getTopInventory().getHolder()
                        instanceof DuelMenuHolder holder
                        && holder.page == DuelMenuPage.INVITATION
                        && holder.invitation == invitation) {
                    target.closeInventory();
                }
            }
            Player challenger = Bukkit.getPlayer(invitation.challengerId);
            if (challenger != null) challenger.sendMessage("§7Lời mời Duel đã hết hạn.");
            return true;
        });
    }

    private void recoverInterruptedMatches() {
        store.recoverInterruptedMatches();
        for (World world : Bukkit.getWorlds()) {
            if (isArenaWorld(world)) {
                clearArenaEntities(world);
                world.getWorldBorder().setCenter(0.0, 0.0);
                world.getWorldBorder().setSize(ARENA_SIZE);
            }
        }
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "lỗi không xác định" : message;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Match match = matchesByPlayer.get(player.getUniqueId());
        if (match == null || match.finished) return;

        // Round deaths do not discard equipment. The Drop Items mode drops
        // the defeated player's final inventory once the match is decided.
        event.setKeepInventory(true);
        event.setDeathMessage(null);
        event.getDrops().clear();
        event.setDroppedExp(0);
        match.roundDeaths.add(player.getUniqueId());
        if (!match.roundResolveScheduled) {
            match.roundResolveScheduled = true;
            Bukkit.getScheduler().runTask(plugin, () -> {
                match.roundResolveScheduled = false;
                resolveRound(match);
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        PendingRestore pending = pendingRespawnRestores.remove(playerId);
        if (pending != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    applyRestore(
                            player,
                            playerId,
                            pending.snapshot,
                            pending.restoreInventory
                    );
                }
            });
            return;
        }

        PostGame postGame = postGames.get(playerId);
        if (postGame != null && !postGame.closed) {
            Match finishedMatch = postGame.match;
            event.setRespawnLocation(
                    spawnFor(finishedMatch, playerId.equals(finishedMatch.playerA))
            );
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && postGames.get(playerId) == postGame) {
                    if (playerId.equals(postGame.winnerId)) {
                        player.setGameMode(GameMode.SURVIVAL);
                        resetCombatVitals(player);
                    } else {
                        player.setGameMode(GameMode.SPECTATOR);
                        player.sendMessage("§7Bạn thua cả loạt Duel. Bạn đang ở chế độ Spectator; dùng /leavefight để rời.");
                    }
                }
            });
            return;
        }

        Match match = matchesByPlayer.get(playerId);
        if (match != null && !match.finished) {
            event.setRespawnLocation(spawnFor(match, playerId.equals(match.playerA)));
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || match.finished) {
                    return;
                }
                if (match.roundResetPending
                        && match.intermissionSpectators.contains(playerId)) {
                    // The respawn screen may be accepted after the original
                    // intermission deadline. Give this player a full ten
                    // seconds as Spectator after they actually respawn.
                    match.roundResetAtMillis = Math.max(
                            match.roundResetAtMillis,
                            System.currentTimeMillis() + 10_000L
                    );
                    player.setGameMode(GameMode.SPECTATOR);
                    player.sendMessage("§7Bạn đang Spectator trong 10 giây trước ván kế tiếp.");
                    scheduleRoundReset(match);
                } else {
                    player.setGameMode(GameMode.SURVIVAL);
                    resetCombatVitals(player);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = event.getDamager() instanceof Player p ? p : null;
        if (attacker == null && event.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }

        if (postGames.containsKey(victim.getUniqueId())
                || (attacker != null && postGames.containsKey(attacker.getUniqueId()))) {
            event.setCancelled(true);
            return;
        }

        Match victimMatch = matchesByPlayer.get(victim.getUniqueId());
        Match attackerMatch = attacker == null ? null : matchesByPlayer.get(attacker.getUniqueId());

        if (victimMatch != null || attackerMatch != null) {
            if (victimMatch == null || attackerMatch == null || victimMatch != attackerMatch
                    || victimMatch.finished || victimMatch.preparing
                    || victimMatch.roundResetPending) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPreparationDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            Match match = matchesByPlayer.get(player.getUniqueId());
            if (match != null && match.preparing) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (isArenaWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isArenaWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (!isArenaWorld(event.getPlayer().getWorld())
                || event.getClickedBlock() == null) {
            return;
        }

        ItemStack used = event.getItem();
        Material usedType = used == null ? Material.AIR : used.getType();
        // Ender pearls and wind charges must remain usable even when the
        // player right-clicks a block. Ordinary block interaction stays disabled.
        if (usedType == Material.ENDER_PEARL || usedType == Material.WIND_CHARGE) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (isArenaWorld(event.getPlayer().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && isArenaWorld(player.getWorld())
                && event.getInventory().getType().isCreatable()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !isArenaWorld(player.getWorld())) {
            return;
        }

        UUID playerId = player.getUniqueId();
        PostGame postGame = postGames.get(playerId);
        if (postGame != null) {
            if (!playerId.equals(postGame.winnerId)) {
                event.setCancelled(true);
            }
            return;
        }

        Match match = matchesByPlayer.get(playerId);
        if (match == null || match.finished || match.roundResetPending
                || player.getGameMode() != GameMode.SURVIVAL) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        Player player = event.getPlayer();
        Match match = matchesByPlayer.get(player.getUniqueId());

        if (match != null && !match.finished
                && match.world.equals(event.getFrom().getWorld())
                && match.world.equals(event.getTo().getWorld())) {
            if (match.preparing) {
                Location from = event.getFrom();
                Location to = event.getTo();
                boolean positionChanged = Double.compare(from.getX(), to.getX()) != 0
                        || Double.compare(from.getY(), to.getY()) != 0
                        || Double.compare(from.getZ(), to.getZ()) != 0;
                if (positionChanged) {
                    // Clamp position only. Preserve yaw and pitch so players
                    // can look around freely during the 10-second preparation.
                    event.setTo(new Location(
                            from.getWorld(),
                            from.getX(),
                            from.getY(),
                            from.getZ(),
                            to.getYaw(),
                            to.getPitch()
                    ));
                }
            }
            return;
        }

        if (isArenaWorld(event.getTo().getWorld())) {
            if (match == null || !match.world.equals(event.getTo().getWorld())) {
                event.setTo(event.getFrom());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (internalTeleports.contains(player.getUniqueId())) return;

        PostGame postGame = postGames.get(player.getUniqueId());
        if (postGame != null && (event.getTo() == null
                || !postGame.match.world.equals(event.getTo().getWorld()))) {
            event.setCancelled(true);
            return;
        }

        Match current = matchesByPlayer.get(player.getUniqueId());
        if (current != null && !current.finished) {
            if (event.getTo() == null
                    || !current.world.equals(event.getTo().getWorld())) {
                event.setCancelled(true);
                return;
            }
            // During the preparation countdown no teleport may move a player.
            // After it ends, same-world ender-pearl teleports are allowed.
            if (current.preparing) {
                event.setCancelled(true);
            }
            return;
        }

        if (isArenaWorld(event.getTo() == null ? null : event.getTo().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String message = event.getMessage().toLowerCase(Locale.ROOT).trim();
        if (matchesByPlayer.containsKey(player.getUniqueId())) {
            if (message.equals("/leavefight") || message.startsWith("/leavefight ")) return;
            event.setCancelled(true);
            player.sendMessage("§cTrong trận Duel chỉ được dùng /leavefight.");
            return;
        }
        if (postGames.containsKey(player.getUniqueId())) {
            if (message.equals("/leavefight") || message.startsWith("/leavefight ")) return;
            event.setCancelled(true);
            player.sendMessage("§cSau Duel Drop, hãy dùng /leavefight để rời đấu trường.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (betInput != null) {
            betInput.cancel(player.getUniqueId());
        }
        Invitation invite = invitationsByTarget.remove(player.getUniqueId());
        if (invite != null) {
            Player challenger = Bukkit.getPlayer(invite.challengerId);
            if (challenger != null) challenger.sendMessage("§cLời mời Duel đã bị hủy vì đối thủ thoát.");
        }
        invitationsByTarget.entrySet().removeIf(entry -> {
            Invitation pending = entry.getValue();
            if (!pending.challengerId.equals(player.getUniqueId())) return false;
            Player target = Bukkit.getPlayer(entry.getKey());
            if (target != null) target.sendMessage("§cLời mời Duel đã bị hủy vì người mời thoát.");
            return true;
        });

        Match match = matchesByPlayer.get(player.getUniqueId());
        if (match != null && !match.finished) {
            UUID winner = match.other(player.getUniqueId());
            if (match.mode == DuelMode.DROP_ITEMS) {
                dropPlayerInventory(player);
            }
            finishMatch(match, winner, player.getName() + " đã thoát máy chủ và bị xử thua.");
        }

        PostGame postGame = postGames.get(player.getUniqueId());
        if (postGame != null) {
            if (player.getUniqueId().equals(postGame.winnerId)) {
                endPostGame(postGame, "§eNgười thắng đã rời máy chủ; giai đoạn nhặt đồ kết thúc.");
            } else {
                postGames.remove(player.getUniqueId());
                postGame.left.add(player.getUniqueId());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        scheduleRecovery(event.getPlayer(), 60L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthCompleted(AuthFormCompletedEvent event) {
        if (event.isSuccessful()) {
            scheduleRecovery(event.getPlayer(), 2L);
        }
    }

    private void scheduleRecovery(Player player, long delay) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            String authWorld = plugin.getConfig().getString("auth-lobby.world", "auth_lobby");
            if (player.getWorld().getName().equalsIgnoreCase(authWorld)) return;
            RecoverySnapshot recovery = store.loadRecovery(player.getUniqueId());
            if (recovery == null) return;
            try {
                PlayerSnapshot snapshot = PlayerSnapshot.deserialize(recovery.snapshot);
                boolean restoreInventory = "ABORTED".equals(recovery.matchState)
                        || !"DROP_ITEMS".equals(recovery.mode);
                snapshot.restore(player, restoreInventory);
                store.deleteRecovery(player.getUniqueId());
                player.sendMessage("§aPSCore đã khôi phục trạng thái người chơi sau Duel bị gián đoạn.");
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Duel recovery failed for " + player.getName()
                        + ": " + exception.getMessage());
                player.sendMessage("§cKhông thể tự khôi phục trạng thái Duel. Hãy liên hệ Staff.");
            }
        }, delay);
    }

    @Override
    public void disable() {
        if (inviteExpiryTask != null) {
            inviteExpiryTask.cancel();
            inviteExpiryTask = null;
        }
        if (betInput != null) {
            betInput.shutdown();
            betInput = null;
        }

        Set<Match> active = new HashSet<>(matchesByArena.values());
        for (Match match : active) {
            abortMatch(match, "Máy chủ đang tắt hoặc cập nhật plugin.");
        }

        Set<PostGame> post = new HashSet<>(postGames.values());
        for (PostGame game : post) {
            endPostGame(game, "§eTrận Duel đã đóng do máy chủ khởi động lại.");
        }
    }

    private enum DuelMenuPage {
        PLAYER_SELECT,
        CONFIGURE,
        BET_CONFIRM,
        DUEL_CONFIRM,
        INVITATION
    }

    private static final class DuelMenuHolder implements InventoryHolder {
        private final UUID viewerId;
        private final DuelMenuPage page;
        private final int pageIndex;
        private final List<UUID> playerChoices;
        private final DuelMenuConfiguration configuration;
        private final Invitation invitation;
        private Inventory inventory;

        private DuelMenuHolder(
                UUID viewerId,
                DuelMenuPage page,
                int pageIndex,
                List<UUID> playerChoices,
                DuelMenuConfiguration configuration,
                Invitation invitation
        ) {
            this.viewerId = viewerId;
            this.page = page;
            this.pageIndex = pageIndex;
            this.playerChoices = List.copyOf(playerChoices);
            this.configuration = configuration;
            this.invitation = invitation;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class DuelMenuConfiguration {
        private final UUID targetId;
        private ArenaType arena = ArenaType.DESERT;
        private int roundsToWin = 1;
        private DuelMode mode = DuelMode.DROP_ITEMS;
        private Money bet = Money.ZERO;

        private DuelMenuConfiguration(UUID targetId) {
            this.targetId = targetId;
        }
    }

    private enum DuelMode {
        DROP_ITEMS("Drop Items"),
        MONEY_BET("Money Bet");

        private final String label;

        DuelMode(String label) {
            this.label = label;
        }
    }

    private enum ArenaType {
        DESERT("Desert", "pscore_duel_desert_flat_v2"),
        PLAINS("Grass Plains", "pscore_duel_plains_flat_v2");

        private final String label;
        private final String worldName;

        ArenaType(String label, String worldName) {
            this.label = label;
            this.worldName = worldName;
        }
    }

    private record Invitation(
            UUID challengerId,
            String challengerName,
            UUID targetId,
            String targetName,
            ArenaType arena,
            int roundsToWin,
            DuelMode mode,
            Money bet,
            long expiresAtMillis
    ) { }

    private static final class Match {
        private final String id;
        private final ArenaType arena;
        private final World world;
        private final UUID playerA;
        private final String nameA;
        private final UUID playerB;
        private final String nameB;
        private final int roundsToWin;
        private final DuelMode mode;
        private final Money bet;
        private final PlayerSnapshot snapshotA;
        private final PlayerSnapshot snapshotB;
        private final Map<UUID, Integer> roundWins = new HashMap<>();
        private final Set<UUID> roundDeaths = new HashSet<>();
        private final Set<UUID> intermissionSpectators = new HashSet<>();
        private int completedRounds;
        private long roundResetAtMillis;
        private BukkitTask roundResetTask;
        private BukkitTask preparationTask;
        private int preparationSeconds;
        private boolean roundResolveScheduled;
        private boolean roundResetPending;
        private boolean preparing;
        private boolean finished;
        private UUID winnerId;

        private Match(
                String id,
                ArenaType arena,
                World world,
                UUID playerA,
                String nameA,
                UUID playerB,
                String nameB,
                int roundsToWin,
                DuelMode mode,
                Money bet,
                PlayerSnapshot snapshotA,
                PlayerSnapshot snapshotB
        ) {
            this.id = id;
            this.arena = arena;
            this.world = world;
            this.playerA = playerA;
            this.nameA = nameA;
            this.playerB = playerB;
            this.nameB = nameB;
            this.roundsToWin = roundsToWin;
            this.mode = mode;
            this.bet = bet;
            this.snapshotA = snapshotA;
            this.snapshotB = snapshotB;
        }

        private UUID other(UUID player) {
            if (playerA.equals(player)) return playerB;
            if (playerB.equals(player)) return playerA;
            return null;
        }

        private String nameOf(UUID player) {
            return playerA.equals(player) ? nameA : nameB;
        }

        private PlayerSnapshot snapshotOf(UUID player) {
            return playerA.equals(player) ? snapshotA
                    : playerB.equals(player) ? snapshotB : null;
        }
    }

    private static final class PostGame {
        private final Match match;
        private final UUID winnerId;
        private final Set<UUID> left = new HashSet<>();
        private BukkitTask task;
        private boolean closed;

        private PostGame(Match match, UUID winnerId) {
            this.match = match;
            this.winnerId = winnerId;
        }
    }

    private record RecoverySnapshot(String snapshot, String matchState, String mode) { }

    private record PendingRestore(PlayerSnapshot snapshot, boolean restoreInventory) { }

    private static final class PlayerSnapshot {
        private final String yaml;

        private PlayerSnapshot(String yaml) { this.yaml = yaml; }

        private static PlayerSnapshot capture(Player player) {
            YamlConfiguration config = new YamlConfiguration();
            config.set("player", player.getUniqueId().toString());
            config.set("inventory.storage", Arrays.asList(player.getInventory().getStorageContents()));
            config.set("inventory.armor", Arrays.asList(player.getInventory().getArmorContents()));
            config.set("inventory.offhand", player.getInventory().getItemInOffHand());
            config.set("location.world", player.getWorld().getName());
            config.set("location.x", player.getLocation().getX());
            config.set("location.y", player.getLocation().getY());
            config.set("location.z", player.getLocation().getZ());
            config.set("location.yaw", player.getLocation().getYaw());
            config.set("location.pitch", player.getLocation().getPitch());
            config.set("game-mode", player.getGameMode().name());
            config.set("health", player.getHealth());
            config.set("food", player.getFoodLevel());
            config.set("saturation", player.getSaturation());
            config.set("level", player.getLevel());
            config.set("exp", player.getExp());
            config.set("fire-ticks", player.getFireTicks());
            config.set("allow-flight", player.getAllowFlight());
            config.set("flying", player.isFlying());
            List<Map<String, Object>> effects = new ArrayList<>();
            for (PotionEffect effect : player.getActivePotionEffects()) {
                effects.add(effect.serialize());
            }
            config.set("effects", effects);
            return new PlayerSnapshot(config.saveToString());
        }

        private static PlayerSnapshot deserialize(String yaml) {
            if (yaml == null || yaml.isBlank()) {
                throw new IllegalArgumentException("Snapshot rỗng.");
            }
            return new PlayerSnapshot(yaml);
        }

        private void restore(Player player, boolean restoreInventory) {
            YamlConfiguration config = new YamlConfiguration();
            try {
                config.loadFromString(yaml);
            } catch (Exception exception) {
                throw new IllegalStateException("Không đọc được snapshot Duel.", exception);
            }

            if (restoreInventory) {
                player.getInventory().setStorageContents(readItems(config.getList("inventory.storage"), 36));
                player.getInventory().setArmorContents(readItems(config.getList("inventory.armor"), 4));
                player.getInventory().setItemInOffHand(config.getItemStack("inventory.offhand"));
            }

            String worldName = config.getString("location.world");
            World world = worldName == null ? null : Bukkit.getWorld(worldName);
            if (world == null && !Bukkit.getWorlds().isEmpty()) {
                world = Bukkit.getWorlds().get(0);
            }
            if (world != null) {
                Location location = new Location(
                        world,
                        config.getDouble("location.x"),
                        config.getDouble("location.y"),
                        config.getDouble("location.z"),
                        (float) config.getDouble("location.yaw"),
                        (float) config.getDouble("location.pitch")
                );
                player.teleport(location, PlayerTeleportEvent.TeleportCause.PLUGIN);
            }

            String gameMode = config.getString("game-mode", GameMode.SURVIVAL.name());
            try {
                player.setGameMode(GameMode.valueOf(gameMode));
            } catch (IllegalArgumentException ignored) {
                player.setGameMode(GameMode.SURVIVAL);
            }

            player.setFireTicks(config.getInt("fire-ticks", 0));
            player.setFoodLevel(config.getInt("food", 20));
            player.setSaturation((float) config.getDouble("saturation", 20.0));
            player.setLevel(config.getInt("level", 0));
            player.setExp((float) config.getDouble("exp", 0.0));
            player.setAllowFlight(config.getBoolean("allow-flight", false));
            if (player.getAllowFlight()) {
                player.setFlying(config.getBoolean("flying", false));
            }

            for (PotionEffect active : new ArrayList<>(player.getActivePotionEffects())) {
                player.removePotionEffect(active.getType());
            }
            for (Map<?, ?> rawEffectMap : config.getMapList("effects")) {
                try {
                    Map<String, Object> effectMap = new HashMap<>();
                    for (Map.Entry<?, ?> entry : rawEffectMap.entrySet()) {
                        if (entry.getKey() instanceof String key) {
                            effectMap.put(key, entry.getValue());
                        }
                    }
                    PotionEffect effect = new PotionEffect(effectMap);
                    player.addPotionEffect(effect, true);
                } catch (RuntimeException ignored) {
                    // Preserve the rest of the snapshot if one legacy effect is invalid.
                }
            }

            double health = config.getDouble("health", player.getMaxHealth());
            player.setHealth(Math.max(1.0, Math.min(player.getMaxHealth(), health)));
            player.setFallDistance(0.0f);
        }

        private static ItemStack[] readItems(List<?> values, int size) {
            ItemStack[] items = new ItemStack[size];
            if (values == null) return items;
            for (int index = 0; index < Math.min(values.size(), size); index++) {
                Object value = values.get(index);
                if (value instanceof ItemStack stack) items[index] = stack;
            }
            return items;
        }
    }

    private static final class DuelStore {
        private final DatabaseManager database;
        private final AccountRepository accounts = new SqliteAccountRepository();
        private final TransactionRepository transactions = new SqliteTransactionRepository();

        private DuelStore(DatabaseManager database) {
            this.database = Objects.requireNonNull(database);
        }

        private void createMatch(Match match) {
            long now = Instant.now().getEpochSecond();
            database.getTransactions().execute(connection -> {
                accounts.createIfAbsent(connection, match.playerA, match.nameA, now);
                accounts.createIfAbsent(connection, match.playerB, match.nameB, now);

                if (match.mode == DuelMode.MONEY_BET) {
                    debitStake(connection, match.playerA, match.bet, match.id, now);
                    debitStake(connection, match.playerB, match.bet, match.id, now);
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO duel_matches "
                                + "(match_id, arena_key, player_a, player_b, mode, rounds, bet, state, created_at, updated_at) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)")) {
                    statement.setString(1, match.id);
                    statement.setString(2, match.arena.name());
                    statement.setString(3, match.playerA.toString());
                    statement.setString(4, match.playerB.toString());
                    statement.setString(5, match.mode.name());
                    statement.setInt(6, match.roundsToWin);
                    statement.setLong(7, match.bet.getAmount());
                    statement.setLong(8, now);
                    statement.setLong(9, now);
                    statement.executeUpdate();
                }
                insertRecovery(connection, match.playerA, match.id, match.snapshotA.yaml, now);
                insertRecovery(connection, match.playerB, match.id, match.snapshotB.yaml, now);
                return null;
            });
        }

        private boolean hasEnoughBalance(UUID playerId, Money amount) {
            try (Connection connection = database.getConnection()) {
                return accounts.find(connection, playerId)
                        .map(account -> account.getBalance().isAtLeast(amount))
                        .orElse(false);
            } catch (SQLException | RuntimeException exception) {
                throw new IllegalStateException(
                        "Không kiểm tra được số dư cược.",
                        exception
                );
            }
        }

        private void debitStake(Connection connection, UUID playerId, Money bet,
                                String matchId, long now) throws SQLException {
            AccountSnapshot account = accounts.find(connection, playerId)
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy tài khoản cược."));
            if (!account.getBalance().isAtLeast(bet)
                    || !accounts.debit(connection, playerId, bet, now)) {
                throw new IllegalStateException("Một trong hai người không đủ tiền cược.");
            }
            recordTransaction(connection, UUID.randomUUID(), playerId, null,
                    bet, TransactionType.DUEL_BET, "Duel stake " + matchId, now);
        }

        private void settleMoneyMatch(Match match, UUID winnerId) {
            long now = Instant.now().getEpochSecond();
            database.getTransactions().execute(connection -> {
                if (!transitionState(connection, match.id, "ACTIVE", "FINISHED", now)) {
                    return null;
                }
                if (match.bet.isZero()) return null;

                if (winnerId == null) {
                    refundStake(connection, match.playerA, match.bet, match.id, now);
                    refundStake(connection, match.playerB, match.bet, match.id, now);
                } else {
                    Money pot = Money.of(Math.multiplyExact(match.bet.getAmount(), 2L));
                    accounts.credit(connection, winnerId, pot, now);
                    recordTransaction(connection, UUID.randomUUID(), null, winnerId,
                            pot, TransactionType.DUEL_PAYOUT, "Duel payout " + match.id, now);
                }
                return null;
            });
        }

        private void refundStake(Connection connection, UUID playerId, Money amount,
                                 String matchId, long now) throws SQLException {
            accounts.credit(connection, playerId, amount, now);
            recordTransaction(connection, UUID.randomUUID(), null, playerId,
                    amount, TransactionType.DUEL_REFUND, "Duel refund " + matchId, now);
        }

        private void recordTransaction(Connection connection, UUID transactionId,
                                       UUID source, UUID target, Money amount,
                                       TransactionType type, String description,
                                       long now) {
            EconomyTransaction transaction = new EconomyTransaction(
                    transactionId,
                    source,
                    target,
                    amount,
                    type,
                    TransactionStatus.PENDING,
                    description,
                    Instant.ofEpochSecond(now)
            );
            transactions.insert(connection, transaction);
            transactions.updateStatus(connection, transactionId,
                    TransactionStatus.COMPLETED, now);
        }

        private void abortOneMatch(Match match) {
            long now = Instant.now().getEpochSecond();
            database.getTransactions().execute(connection -> {
                if (!transitionState(connection, match.id, "ACTIVE", "ABORTED", now)) {
                    return null;
                }
                if (match.mode == DuelMode.MONEY_BET && !match.bet.isZero()) {
                    refundStake(connection, match.playerA, match.bet, match.id, now);
                    refundStake(connection, match.playerB, match.bet, match.id, now);
                }
                return null;
            });
        }

        private void setState(String matchId, String state) {
            database.getTransactions().execute(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE duel_matches SET state = ?, updated_at = ? WHERE match_id = ?")) {
                    statement.setString(1, state);
                    statement.setLong(2, Instant.now().getEpochSecond());
                    statement.setString(3, matchId);
                    statement.executeUpdate();
                }
                return null;
            });
        }

        private void recoverInterruptedMatches() {
            long now = Instant.now().getEpochSecond();
            database.getTransactions().execute(connection -> {
                List<StoredMatch> active = new ArrayList<>();
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT match_id, player_a, player_b, mode, bet FROM duel_matches WHERE state = 'ACTIVE'");
                     ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        active.add(new StoredMatch(
                                result.getString("match_id"),
                                UUID.fromString(result.getString("player_a")),
                                UUID.fromString(result.getString("player_b")),
                                result.getString("mode"),
                                result.getLong("bet")
                        ));
                    }
                }

                for (StoredMatch match : active) {
                    if ("MONEY_BET".equals(match.mode) && match.bet > 0) {
                        Money bet = Money.of(match.bet);
                        refundStake(connection, match.playerA, bet, match.id, now);
                        refundStake(connection, match.playerB, bet, match.id, now);
                    }
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE duel_matches SET state = 'ABORTED', updated_at = ? "
                                    + "WHERE match_id = ? AND state = 'ACTIVE'")) {
                        update.setLong(1, now);
                        update.setString(2, match.id);
                        update.executeUpdate();
                    }
                }
                return null;
            });
        }

        private boolean transitionState(Connection connection, String matchId,
                                        String expected, String next, long now)
                throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE duel_matches SET state = ?, updated_at = ? "
                            + "WHERE match_id = ? AND state = ?")) {
                statement.setString(1, next);
                statement.setLong(2, now);
                statement.setString(3, matchId);
                statement.setString(4, expected);
                return statement.executeUpdate() == 1;
            }
        }

        private void insertRecovery(Connection connection, UUID playerId,
                                    String matchId, String snapshot, long now)
                throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT OR REPLACE INTO duel_player_recovery "
                            + "(player_uuid, match_id, snapshot_data, created_at) VALUES (?, ?, ?, ?)")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, matchId);
                statement.setString(3, snapshot);
                statement.setLong(4, now);
                statement.executeUpdate();
            }
        }

        private boolean hasRecovery(UUID playerId) {
            try (Connection connection = database.getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT 1 FROM duel_player_recovery WHERE player_uuid = ? LIMIT 1")) {
                statement.setString(1, playerId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    return result.next();
                }
            } catch (SQLException exception) {
                throw new IllegalStateException("Không kiểm tra được dữ liệu khôi phục Duel.", exception);
            }
        }

        private RecoverySnapshot loadRecovery(UUID playerId) {
            try (Connection connection = database.getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT r.snapshot_data, m.state, m.mode "
                                 + "FROM duel_player_recovery r "
                                 + "JOIN duel_matches m ON m.match_id = r.match_id "
                                 + "WHERE r.player_uuid = ?")) {
                statement.setString(1, playerId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) return null;
                    return new RecoverySnapshot(
                            result.getString("snapshot_data"),
                            result.getString("state"),
                            result.getString("mode")
                    );
                }
            } catch (SQLException exception) {
                throw new IllegalStateException("Không đọc được dữ liệu khôi phục Duel.", exception);
            }
        }

        private void deleteRecovery(UUID playerId) {
            database.getTransactions().execute(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM duel_player_recovery WHERE player_uuid = ?")) {
                    statement.setString(1, playerId.toString());
                    statement.executeUpdate();
                }
                return null;
            });
        }

        private record StoredMatch(String id, UUID playerA, UUID playerB,
                                   String mode, long bet) { }
    }
}
