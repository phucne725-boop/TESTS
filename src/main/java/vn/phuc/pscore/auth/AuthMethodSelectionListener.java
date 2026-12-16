package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;

/** One shared Java/Bedrock inventory menu for choosing chat input or an authentication form. */
public final class AuthMethodSelectionListener implements Listener {

    private static final String TITLE = "§8PS-SMP | Xác thực";

    private final Plugin plugin;
    private final AuthService authService;
    private final AuthFormCoordinator formCoordinator;
    private final AuthChatInputListener chatInputListener;
    private final AuthLobbyStateManager stateManager;

    public AuthMethodSelectionListener(
            Plugin plugin,
            AuthService authService,
            AuthFormCoordinator formCoordinator,
            AuthChatInputListener chatInputListener,
            AuthLobbyStateManager stateManager
    ) {
        this.plugin = plugin;
        this.authService = authService;
        this.formCoordinator = formCoordinator;
        this.chatInputListener = chatInputListener;
        this.stateManager = stateManager;
    }

    public static boolean isSelectionInventory(Inventory inventory) {
        return inventory != null && inventory.getHolder() instanceof SelectionHolder;
    }

    public boolean openSelection(Player player) {
        if (player == null || !player.isOnline()
                || authService.isAuthenticated(player.getUniqueId())
                || !stateManager.isPending(player.getUniqueId())) {
            return false;
        }

        Inventory current = player.getOpenInventory().getTopInventory();
        if (current.getHolder() instanceof SelectionHolder holder
                && holder.playerId.equals(player.getUniqueId())) {
            return true;
        }

        AuthFormType initialType = formCoordinator.getInitialType(player.getUniqueId());
        String action = initialType == AuthFormType.REGISTER ? "đăng ký" : "đăng nhập";
        SelectionHolder holder = new SelectionHolder(player.getUniqueId(), initialType);
        Inventory inventory = Bukkit.createInventory(holder, 27, TITLE);
        holder.bind(inventory);

        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        inventory.setItem(11, item(
                Material.WRITABLE_BOOK,
                "§a§lChat",
                List.of(
                        "§7Nhập mật khẩu trực tiếp trong chat.",
                        "§7Tin nhắn mật khẩu sẽ bị ẩn hoàn toàn.",
                        "§eNhấn để " + action + " bằng Chat."
                )
        ));
        inventory.setItem(15, item(
                Material.BOOK,
                "§b§lMenu",
                List.of(
                        "§7Mở biểu mẫu xác thực.",
                        "§7Java dùng Paper Dialog; Bedrock dùng Cumulus.",
                        "§eNhấn để " + action + " bằng Menu."
                )
        ));
        inventory.setItem(22, item(
                Material.BARRIER,
                "§cĐóng",
                List.of("§7Menu xác thực sẽ tự hiện lại nếu bạn chưa đăng nhập.")
        ));

        player.openInventory(inventory);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof SelectionHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId.equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
            return;
        }

        int slot = event.getRawSlot();
        if (slot == 11) {
            holder.selected = true;
            player.closeInventory();
            if (!chatInputListener.begin(player, holder.formType)) {
                reopen(player);
            }
        } else if (slot == 15) {
            holder.selected = true;
            player.closeInventory();
            if (!formCoordinator.openForm(player, holder.formType)) {
                player.sendMessage("§eMenu xác thực không khả dụng ở phiên bản server này; chuyển sang Chat riêng.");
                if (!chatInputListener.begin(player, holder.formType)) {
                    reopen(player);
                }
            }
        } else if (slot == 22) {
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SelectionHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SelectionHolder holder)
                || holder.selected
                || !(event.getPlayer() instanceof Player player)) {
            return;
        }

        reopen(player);
    }

    private void reopen(Player player) {
        UUID playerId = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player current = Bukkit.getPlayer(playerId);
            if (current != null && current.isOnline()
                    && stateManager.isPending(playerId)
                    && !authService.isAuthenticated(playerId)) {
                openSelection(current);
            }
        }, 1L);
    }

    public void clearAll() {
        // Selection state is carried by each inventory holder; there is no retained session map.
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static final class SelectionHolder implements InventoryHolder {
        private final UUID playerId;
        private final AuthFormType formType;
        private Inventory inventory;
        private boolean selected;

        private SelectionHolder(UUID playerId, AuthFormType formType) {
            this.playerId = playerId;
            this.formType = formType;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
            }
