package vn.phuc.pscore.sell.menu;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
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
import vn.phuc.pscore.sell.SellQuoteLine;
import vn.phuc.pscore.sell.SellQuoteService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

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
        showList(player, session);
    }

    private void showList(
            Player player,
            SellMenuSession session
    ) {
        session.setType(SellMenuType.LIST);
        player.openInventory(
                renderer.renderList(player, session)
        );
    }

    private void showConfirm(
            Player player,
            SellMenuSession session
    ) {
        try {
            SellQuote quote = quotes.createQuote(
                    session.getSelected()
            );

            session.setType(SellMenuType.CONFIRM);

            player.openInventory(
                    renderer.renderConfirm(player, session, quote)
            );
        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cBạn chưa chọn vật phẩm có thể bán."
            );
            showList(player, session);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SellMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.getPlayerId().equals(player.getUniqueId())
                || event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        SellMenuSession session = sessions.get(
                player.getUniqueId()
        );

        if (session == null) {
            return;
        }

        holder.getAction(event.getRawSlot()).ifPresent(action ->
                handle(
                        player,
                        session,
                        action,
                        event.getRawSlot()
                )
        );
    }

    private void handle(
            Player player,
            SellMenuSession session,
            SellMenuAction action,
            int slot
    ) {
        switch (action) {
            case SELECT_ITEM -> selectItem(
                    player,
                    session,
                    slot
            );

            case PREVIOUS_PAGE -> {
                session.previousPage();
                showList(player, session);
            }

            case NEXT_PAGE -> {
                int pages = Math.max(
                        1,
                        (int) Math.ceil(
                                catalog.getAll().stream()
                                        .filter(entry -> entry.isSellable())
                                        .count()
                                        / (double) SellMenuSettings.PAGE_SIZE
                        )
                );

                session.nextPage(pages);
                showList(player, session);
            }

            case PREVIEW -> showConfirm(player, session);

            case CONFIRM -> confirm(player, session);

            case CANCEL -> showList(player, session);

            case CLOSE -> player.closeInventory();
        }
    }

    private void selectItem(
            Player player,
            SellMenuSession session,
            int slot
    ) {
        Inventory top = player.getOpenInventory().getTopInventory();
        ItemStack displayed = top.getItem(slot);

        if (displayed == null || displayed.getType().isAir()) {
            return;
        }

        Material material = displayed.getType();
        int amount = count(player.getInventory(), material);

        if (amount <= 0) {
            player.sendMessage(
                    "§cBạn không có vật phẩm này trong túi."
            );
            return;
        }

        session.select(material, amount);

        player.sendMessage(
                "§aĐã chọn §f" + amount + "x "
                        + SellMenuText.materialName(material)
        );
    }

    private void confirm(
            Player player,
            SellMenuSession session
    ) {
        SellQuote quote;

        try {
            quote = quotes.createQuote(session.getSelected());
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo báo giá bán."
            );
            showList(player, session);
            return;
        }

        List<ItemStack> removed = new ArrayList<>();

        try {
            for (SellQuoteLine line : quote.getLines()) {
                if (!removeExact(
                        player.getInventory(),
                        line.getMaterial(),
                        line.getAmount(),
                        removed
                )) {
                    restore(player, removed);

                    player.sendMessage(
                            "§cSố lượng vật phẩm đã thay đổi. "
                                    + "Giao dịch bị hủy."
                    );

                    showList(player, session);
                    return;
                }
            }

            EconomyOperationResult result = economy.deposit(
                    player.getUniqueId(),
                    player.getName(),
                    quote.getTotalPrice(),
                    TransactionType.SERVER_SELL,
                    "Sell menu transaction"
            );

            /*
             * History là phần ghi nhận sau giao dịch.
             * Nếu ghi lịch sử thất bại, không hoàn lại vật phẩm
             * vì tiền bán đã được cộng thành công.
             */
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
                } catch (RuntimeException historyError) {
                    // Không được rollback một giao dịch đã thanh toán.
                }
            }

            sessions.remove(player.getUniqueId());
            player.closeInventory();

            player.sendMessage(
                    "§aĐã bán vật phẩm và nhận §f"
                            + SellMenuText.money(
                                    quote.getTotalPrice()
                            )
            );

        } catch (RuntimeException exception) {
            restore(player, removed);

            player.sendMessage(
                    "§cGiao dịch thất bại. "
                            + "Vật phẩm đã được hoàn lại."
            );

            showList(player, session);
        }
    }

    private static int count(
            PlayerInventory inventory,
            Material material
    ) {
        int total = 0;

        for (ItemStack item : inventory.getStorageContents()) {
            if (item != null && item.getType() == material) {
                total = Math.addExact(
                        total,
                        item.getAmount()
                );
            }
        }

        return total;
    }

    private static boolean removeExact(
            PlayerInventory inventory,
            Material material,
            int amount,
            List<ItemStack> removed
    ) {
        if (count(inventory, material) < amount) {
            return false;
        }

        int remaining = amount;
        ItemStack[] contents = inventory.getStorageContents();

        for (int slot = 0;
             slot < contents.length && remaining > 0;
             slot++) {

            ItemStack item = contents[slot];

            if (item == null || item.getType() != material) {
                continue;
            }

            int take = Math.min(
                    remaining,
                    item.getAmount()
            );

            ItemStack copy = item.clone();
            copy.setAmount(take);
            removed.add(copy);

            remaining -= take;

            if (take == item.getAmount()) {
                contents[slot] = null;
            } else {
                item.setAmount(item.getAmount() - take);
                contents[slot] = item;
            }
        }

        inventory.setStorageContents(contents);
        return remaining == 0;
    }

    private static void restore(
            Player player,
            List<ItemStack> removed
    ) {
        for (ItemStack item : removed) {
            Map<Integer, ItemStack> leftovers =
                    player.getInventory().addItem(item);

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
        if (event.getView().getTopInventory().getHolder()
                instanceof SellMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }
    }
