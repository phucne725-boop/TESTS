package vn.phuc.pscore.sell.menu;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import vn.phuc.pscore.economy.EconomyOperationResult;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.TransactionType;
import vn.phuc.pscore.history.HistoryCategory;
import vn.phuc.pscore.history.HistoryService;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellQuote;
import vn.phuc.pscore.sell.SellQuoteService;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** Players place actual inventory items into this GUI before selling them. */
public final class SellMenuController implements Listener {

    private final SellPriceCatalog catalog;
    private final SellQuoteService quotes;
    private final EconomyService economy;
    private final SellMenuRenderer renderer;

    private final Map<UUID, SellMenuSession> sessions =
            new ConcurrentHashMap<>();

    private volatile HistoryService historyService;

    public SellMenuController(
            SellPriceCatalog catalog,
            SellQuoteService quotes,
            EconomyService economy
    ) {
        this.catalog = catalog;
        this.quotes = quotes;
        this.economy = economy;
        this.renderer = new SellMenuRenderer(catalog);
    }

    public void setHistoryService(HistoryService historyService) {
        this.historyService = historyService;
    }

    public void open(Player player) {
        SellMenuSession session =
                new SellMenuSession(player.getUniqueId());

        sessions.put(player.getUniqueId(), session);
        showDeposit(player, session, List.of());
    }

    private void showDeposit(
            Player player,
            SellMenuSession session,
            List<ItemStack> restoreItems
    ) {
        session.setType(SellMenuType.DEPOSIT);

        Inventory inventory = renderer.renderDeposit(
                player,
                session
        );

        int slot = 0;

        if (restoreItems != null) {
            for (ItemStack item : restoreItems) {
                if (item == null || item.getType().isAir()) {
                    continue;
                }

                while (slot < SellMenuSettings.DEPOSIT_SLOT_COUNT
                        && inventory.getItem(slot) != null) {
                    slot++;
                }

                if (slot >= SellMenuSettings.DEPOSIT_SLOT_COUNT) {
                    returnItems(player, List.of(item));
                } else {
                    inventory.setItem(slot++, item.clone());
                }
            }
        }

        boolean replacingSellMenu =
                player.getOpenInventory()
                        .getTopInventory()
                        .getHolder() instanceof SellMenuHolder;

        session.setTransitioning(replacingSellMenu);
        player.openInventory(inventory);
    }

    private void showConfirm(
            Player player,
            SellMenuSession session
    ) {
        Inventory current = player.getOpenInventory().getTopInventory();
        List<ItemStack> items = collectDeposit(current);

        if (items.isEmpty()) {
            player.sendMessage(
                    "§cBạn hãy bỏ vật phẩm vào khung bán trước."
            );
            return;
        }

        try {
            SellQuote quote = quotes.createQuote(
                    toAmounts(items)
            );

            for (ItemStack item : items) {
                if (catalog.getSellPrice(item.getType()).isEmpty()) {
                    throw new IllegalArgumentException(
                            "Vật phẩm "
                                    + item.getType().name()
                                    + " không có giá bán."
                    );
                }
            }

            session.setPendingItems(items);
            clearDeposit(current);
            session.setType(SellMenuType.CONFIRM);
            session.setTransitioning(true);

            player.openInventory(
                    renderer.renderConfirm(
                            player,
                            session,
                            quote
                    )
            );

        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cKhông thể bán: " + exception.getMessage()
            );
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SellMenuHolder holder)) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.getPlayerId().equals(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        SellMenuSession session = sessions.get(
                player.getUniqueId()
        );

        if (session == null) {
            event.setCancelled(true);
            return;
        }

        Inventory top = event.getView().getTopInventory();

        if (event.getClickedInventory() == top) {
            int rawSlot = event.getRawSlot();

            if (holder.getType() == SellMenuType.DEPOSIT
                    && SellMenuLayout.isDepositSlot(rawSlot)) {
                // Allow normal cursor placement/removal in deposit slots.
                return;
            }

            event.setCancelled(true);

            holder.getAction(rawSlot).ifPresent(action ->
                    handle(player, session, action)
            );

            return;
        }

        if (event.getClickedInventory() instanceof PlayerInventory
                && holder.getType() == SellMenuType.DEPOSIT
                && event.isShiftClick()) {
            event.setCancelled(true);
            moveShiftClickedStack(
                    player,
                    top,
                    event.getSlot()
            );
            return;
        }

        if (holder.getType() == SellMenuType.CONFIRM) {
            event.setCancelled(true);
        }
    }

    private void handle(
            Player player,
            SellMenuSession session,
            SellMenuAction action
    ) {
        switch (action) {
            case PREVIEW -> showConfirm(player, session);

            case CONFIRM -> confirm(player, session);

            case CANCEL -> showDeposit(
                    player,
                    session,
                    session.takePendingItems()
            );

            case RETURN_ITEMS -> {
                Inventory top = player.getOpenInventory().getTopInventory();
                List<ItemStack> items = collectDeposit(top);

                clearDeposit(top);
                sessions.remove(player.getUniqueId());
                player.closeInventory();

                returnItems(player, items);

                player.sendMessage(
                        "§aĐã trả vật phẩm về túi đồ."
                );
            }

            case CLOSE -> player.closeInventory();
        }
    }

    private void confirm(
            Player player,
            SellMenuSession session
    ) {
        List<ItemStack> items = session.getPendingItems();

        if (items.isEmpty()) {
            player.sendMessage(
                    "§cPhiên bán đã hết vật phẩm. Hãy thử lại."
            );

            showDeposit(player, session, List.of());
            return;
        }

        SellQuote quote;

        try {
            quote = quotes.createQuote(toAmounts(items));

            for (ItemStack item : items) {
                if (catalog.getSellPrice(item.getType()).isEmpty()) {
                    throw new IllegalArgumentException(
                            "Vật phẩm "
                                    + item.getType().name()
                                    + " không còn giá bán."
                    );
                }
            }

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo báo giá bán: "
                            + exception.getMessage()
            );

            showDeposit(
                    player,
                    session,
                    session.takePendingItems()
            );
            return;
        }

        try {
            EconomyOperationResult result = economy.deposit(
                    player.getUniqueId(),
                    player.getName(),
                    quote.getTotalPrice(),
                    TransactionType.SERVER_SELL,
                    "Sell menu transaction"
            );

            HistoryService history = historyService;

            if (history != null) {
                try {
                    String details = quote.getLines().stream()
                            .map(line ->
                                    line.getAmount()
                                            + "x "
                                            + line.getMaterial().name()
                            )
                            .collect(Collectors.joining(", "));

                    history.recordOnce(
                            "sell:" + result.getTransactionId(),
                            player.getUniqueId(),
                            HistoryCategory.SELL,
                            "Bán vật phẩm",
                            details,
                            quote.getTotalPrice().getAmount()
                    );

                } catch (RuntimeException ignored) {
                    // The money transaction already succeeded.
                }
            }

            session.takePendingItems();
            sessions.remove(player.getUniqueId());
            player.closeInventory();

            player.sendMessage(
                    "§aĐã bán vật phẩm và nhận §f"
                            + SellMenuText.money(
                                    quote.getTotalPrice()
                            )
            );

        } catch (RuntimeException exception) {
            sessions.remove(player.getUniqueId());
            player.closeInventory();

            returnItems(
                    player,
                    session.takePendingItems()
            );

            player.sendMessage(
                    "§cGiao dịch thất bại. Vật phẩm đã được trả lại."
            );
        }
    }

    private void moveShiftClickedStack(
            Player player,
            Inventory top,
            int playerSlot
    ) {
        ItemStack source = player.getInventory().getItem(playerSlot);

        if (source == null || source.getType().isAir()) {
            return;
        }

        ItemStack remaining = source.clone();

        for (int slot = 0;
             slot < SellMenuSettings.DEPOSIT_SLOT_COUNT;
             slot++) {

            ItemStack target = top.getItem(slot);

            if (target == null || target.getType().isAir()) {
                int moved = Math.min(
                        remaining.getAmount(),
                        remaining.getMaxStackSize()
                );

                ItemStack placed = remaining.clone();
                placed.setAmount(moved);
                top.setItem(slot, placed);

                remaining.setAmount(
                        remaining.getAmount() - moved
                );

                if (remaining.getAmount() <= 0) {
                    break;
                }

            } else if (target.isSimilar(remaining)
                    && target.getAmount() < target.getMaxStackSize()) {

                int moved = Math.min(
                        remaining.getAmount(),
                        target.getMaxStackSize() - target.getAmount()
                );

                target.setAmount(target.getAmount() + moved);
                remaining.setAmount(
                        remaining.getAmount() - moved
                );

                top.setItem(slot, target);

                if (remaining.getAmount() <= 0) {
                    break;
                }
            }
        }

        if (remaining.getAmount() <= 0) {
            player.getInventory().setItem(playerSlot, null);
        } else {
            player.getInventory().setItem(playerSlot, remaining);

            player.sendMessage(
                    "§eKhung bán đã đầy; một phần vật phẩm vẫn ở trong túi."
            );
        }
    }

    private List<ItemStack> collectDeposit(Inventory inventory) {
        List<ItemStack> items = new ArrayList<>();

        for (int slot = 0;
             slot < SellMenuSettings.DEPOSIT_SLOT_COUNT;
             slot++) {

            ItemStack item = inventory.getItem(slot);

            if (item != null && !item.getType().isAir()) {
                items.add(item.clone());
            }
        }

        return items;
    }

    private void clearDeposit(Inventory inventory) {
        for (int slot = 0;
             slot < SellMenuSettings.DEPOSIT_SLOT_COUNT;
             slot++) {
            inventory.setItem(slot, null);
        }
    }

    private Map<Material, Integer> toAmounts(List<ItemStack> items) {
        Map<Material, Integer> amounts =
                new EnumMap<>(Material.class);

        for (ItemStack item : items) {
            if (item == null || item.getType().isAir()) {
                continue;
            }

            amounts.merge(
                    item.getType(),
                    item.getAmount(),
                    (left, right) -> Math.addExact(left, right)
            );
        }

        return amounts;
    }

    private void returnItems(
            Player player,
            List<ItemStack> items
    ) {
        for (ItemStack item : items) {
            if (item == null || item.getType().isAir()) {
                continue;
            }

            Map<Integer, ItemStack> leftovers =
                    player.getInventory().addItem(item.clone());

            leftovers.values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(
                            player.getLocation(),
                            leftover
                    )
            );
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SellMenuHolder holder)) {
            return;
        }

        if (holder.getType() != SellMenuType.DEPOSIT) {
            event.setCancelled(true);
            return;
        }

        boolean onlyDepositSlots = event.getRawSlots()
                .stream()
                .allMatch(SellMenuLayout::isDepositSlot);

        if (!onlyDepositSlots) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder()
                instanceof SellMenuHolder holder)) {
            return;
        }

        SellMenuSession session = sessions.get(
                holder.getPlayerId()
        );

        if (session == null) {
            return;
        }

        if (session.isTransitioning()) {
            session.setTransitioning(false);
            return;
        }

        if (event.getPlayer() instanceof Player player) {
            if (holder.getType() == SellMenuType.DEPOSIT) {
                returnItems(
                        player,
                        collectDeposit(event.getInventory())
                );
            } else {
                returnItems(
                        player,
                        session.takePendingItems()
                );
            }
        }

        sessions.remove(holder.getPlayerId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();

        SellMenuSession session = sessions.remove(
                player.getUniqueId()
        );

        if (session == null) {
            return;
        }

        if (player.getOpenInventory()
                .getTopInventory()
                .getHolder() instanceof SellMenuHolder holder
                && holder.getType() == SellMenuType.DEPOSIT) {

            returnItems(
                    player,
                    collectDeposit(
                            player.getOpenInventory().getTopInventory()
                    )
            );
        }

        returnItems(
                player,
                session.takePendingItems()
        );
    }
    }
