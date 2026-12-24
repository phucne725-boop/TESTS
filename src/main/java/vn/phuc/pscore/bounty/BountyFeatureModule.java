package vn.phuc.pscore.bounty;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.economy.MoneyParser;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.teleport.CombatLogDeathEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class BountyFeatureModule
        implements PSCore.FeatureModule, CommandExecutor, Listener {

    private static final int[] TOP_SLOTS = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21
    };

    private PSCore plugin;
    private BountyService service;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        BountyRepository repository = new BountyRepository(
                plugin.getDatabaseManager()
        );

        service = new BountyService(
                plugin.getDatabaseManager(),
                repository
        );

        register("addbounty");
        register("bounty");
        register("bountytop");

        Bukkit.getPluginManager().registerEvents(this, plugin);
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

        return switch (name) {
            case "addbounty" -> addBounty(sender, args);
            case "bounty" -> showBounty(sender, args);
            case "bountytop" -> showTop(sender, args);
            default -> true;
        };
    }

    private boolean addBounty(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "§cLệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length != 2) {
            player.sendMessage(
                    "§eSử dụng: /addbounty <người chơi> <số tiền>"
            );
            return true;
        }

        BountyRepository.KnownPlayer target =
                service.findPlayerByName(args[0]).orElse(null);

        if (target == null) {
            player.sendMessage(
                    "§cKhông tìm thấy người chơi này trong dữ liệu máy chủ."
            );
            return true;
        }

        if (target.playerId().equals(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn không thể tự đặt bounty cho chính mình."
            );
            return true;
        }

        final Money amount;

        try {
            amount = MoneyParser.parsePositive(args[1]);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cSố tiền không hợp lệ. Ví dụ: 1000, 10k, 1m."
            );
            return true;
        }

        try {
            BountyRepository.BountyEntry updated = service.addBounty(
                    player.getUniqueId(),
                    player.getName(),
                    target.playerId(),
                    target.playerName(),
                    amount
            );

            player.sendMessage(
                    "§aĐã đặt thêm §e"
                            + MoneyFormatter.format(amount)
                            + "§a lên §f"
                            + target.playerName()
                            + "§a. Tổng bounty hiện tại: §6"
                            + MoneyFormatter.format(
                                    Money.of(updated.amount())
                            )
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not add bounty for " + target.playerName()
                            + ": " + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể đặt bounty: " + safeMessage(exception)
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        return true;
    }

    private boolean showBounty(CommandSender sender, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(
                    "§eSử dụng: /bounty <người chơi>"
            );
            return true;
        }

        BountyRepository.KnownPlayer target =
                service.findPlayerByName(args[0]).orElse(null);

        if (target == null) {
            sender.sendMessage(
                    "§cKhông tìm thấy người chơi này trong dữ liệu máy chủ."
            );
            return true;
        }

        long amount = service.getBounty(target.playerId())
                .map(BountyRepository.BountyEntry::amount)
                .orElse(0L);

        sender.sendMessage(
                "§6Bounty của §f" + target.playerName()
                        + "§6: §e"
                        + MoneyFormatter.format(Money.of(amount))
        );

        return true;
    }

    private boolean showTop(CommandSender sender, String[] args) {
        if (args.length != 0) {
            sender.sendMessage("§eSử dụng: /bountytop");
            return true;
        }

        List<BountyRepository.BountyEntry> entries = service.getTop(10);
        if (sender instanceof Player player) {
            long own = service.getBounty(player.getUniqueId())
                    .map(BountyRepository.BountyEntry::amount)
                    .orElse(0L);
            openBountyTop(player, own, entries);
            return true;
        }

        sender.sendMessage("§6§lTOP BOUNTY §8(§f10§8)");
        if (entries.isEmpty()) {
            sender.sendMessage("§7Chưa có người chơi nào bị đặt bounty.");
            return true;
        }
        for (int index = 0; index < entries.size(); index++) {
            BountyRepository.BountyEntry entry = entries.get(index);
            sender.sendMessage("§e#" + (index + 1) + " §f" + entry.targetName()
                    + " §8- §6" + MoneyFormatter.format(Money.of(entry.amount())));
        }
        return true;
    }

    private void openBountyTop(
            Player viewer,
            long ownBounty,
            List<BountyRepository.BountyEntry> entries
    ) {
        BountyTopHolder holder = new BountyTopHolder(viewer.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                45,
                "§8PS-SMP §7» §6Top Bounty"
        );
        holder.bind(inventory);

        ItemStack filler = menuItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }
        inventory.setItem(4, menuItem(
                Material.WRITABLE_BOOK,
                "§6§lBẢNG XẾP HẠNG BOUNTY",
                "§7Top 10 người đang có bounty cao nhất.",
                "§7Bounty được cộng dồn theo từng mục tiêu."
        ));
        inventory.setItem(31, playerHead(
                viewer.getUniqueId(),
                "§aBounty của bạn",
                "§7Tổng hiện tại: §6" + MoneyFormatter.format(Money.of(ownBounty))
        ));

        if (entries.isEmpty()) {
            inventory.setItem(22, menuItem(
                    Material.BARRIER,
                    "§cChưa có bounty",
                    "§7Hiện chưa có người chơi nào bị đặt bounty."
            ));
        } else {
            for (int index = 0; index < entries.size() && index < TOP_SLOTS.length; index++) {
                BountyRepository.BountyEntry entry = entries.get(index);
                inventory.setItem(TOP_SLOTS[index], playerHead(
                        entry.targetId(),
                        "§e#" + (index + 1) + " §f" + entry.targetName(),
                        "§7Bounty: §6" + MoneyFormatter.format(Money.of(entry.amount())),
                        index == 0 ? "§6Mục tiêu có bounty cao nhất" : "§7Tiền thưởng khi hạ gục mục tiêu"
                ));
            }
        }
        inventory.setItem(40, menuItem(Material.BARRIER, "§cĐóng", "§7Đóng bảng xếp hạng."));
        viewer.openInventory(inventory);
    }

    private ItemStack playerHead(UUID playerId, String name, String... lore) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = stack.getItemMeta();
        if (rawMeta instanceof SkullMeta meta) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(playerId);
            meta.setOwningPlayer(offline);
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack menuItem(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler
    public void onBountyTopClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BountyTopHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())) {
            return;
        }
        if (event.getRawSlot() == 40) {
            player.closeInventory();
        }
    }

    @EventHandler
    public void onBountyTopDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BountyTopHolder) {
            event.setCancelled(true);
        }
    }

    private static final class BountyTopHolder implements InventoryHolder {
        private final UUID viewerId;
        private Inventory inventory;

        private BountyTopHolder(UUID viewerId) {
            this.viewerId = viewerId;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        if (killer == null
                || killer.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }

        claim(
                victim.getUniqueId(),
                victim.getName(),
                killer.getUniqueId(),
                killer.getName()
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCombatLogDeath(CombatLogDeathEvent event) {
        if (event.getKillerId() == null
                || event.getKillerId().equals(event.getVictimId())) {
            return;
        }

        claim(
                event.getVictimId(),
                event.getVictimName(),
                event.getKillerId(),
                event.getKillerName() == null
                        ? event.getKillerId().toString()
                        : event.getKillerName()
        );
    }

    private void claim(
            UUID targetId,
            String targetName,
            UUID killerId,
            String killerName
    ) {
        try {
            service.claimBounty(
                    targetId,
                    targetName,
                    killerId,
                    killerName
            ).ifPresent(payout -> {
                String message = "§6§lBOUNTY §f"
                        + payout.killerName()
                        + " §7đã nhận §e"
                        + MoneyFormatter.format(payout.amount())
                        + " §7sau khi hạ gục §c"
                        + payout.targetName()
                        + "§7!";

                Bukkit.broadcastMessage(message);

                Player killer = Bukkit.getPlayer(
                        payout.killerId()
                );

                if (killer != null) {
                    plugin.getSoundService().play(
                            killer,
                            SoundCue.SUCCESS
                    );
                }
            });

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not pay bounty for " + targetName
                            + ": " + exception.getMessage()
            );
        }
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();

        if (message == null || message.isBlank()) {
            return "lỗi dữ liệu hoặc số dư không đủ";
        }

        if (exception.getClass().getSimpleName()
                .contains("InsufficientFunds")) {
            return "số dư không đủ";
        }

        return message;
    }

    @Override
    public void disable() {
        service = null;
        plugin = null;
    }
}
