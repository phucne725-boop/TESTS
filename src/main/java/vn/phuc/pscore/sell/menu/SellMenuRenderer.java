package vn.phuc.pscore.sell.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellPriceEntry;
import vn.phuc.pscore.sell.SellQuote;

import java.util.ArrayList;
import java.util.List;

public final class SellMenuRenderer {

    private final SellPriceCatalog catalog;

    public SellMenuRenderer(SellPriceCatalog catalog) {
        this.catalog = catalog;
    }

    public Inventory renderList(
            Player player,
            SellMenuSession session
    ) {
        SellMenuHolder holder = new SellMenuHolder(
                player.getUniqueId(),
                SellMenuType.LIST
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                SellMenuSettings.LIST_SIZE,
                SellMenuText.title(SellMenuType.LIST)
        );
        holder.bind(inventory);

        List<SellPriceEntry> entries = catalog.getAll().stream()
                .filter(SellPriceEntry::isSellable)
                .toList();

        int start = session.getPage() * SellMenuSettings.PAGE_SIZE;
        int end = Math.min(start + SellMenuSettings.PAGE_SIZE,
                entries.size());

        for (int index = start; index < end; index++) {
            SellPriceEntry entry = entries.get(index);
            int slot = index - start;

            inventory.setItem(slot,
                    SellMenuItemFactory.sellable(entry));
            holder.setAction(slot, SellMenuAction.SELECT_ITEM);
        }

        inventory.setItem(SellMenuSettings.PREVIOUS_SLOT,
                SellMenuItemFactory.button(
                        Material.ARROW,
                        "§eTrang trước",
                        List.of()
                ));
        holder.setAction(
                SellMenuSettings.PREVIOUS_SLOT,
                SellMenuAction.PREVIOUS_PAGE
        );

        inventory.setItem(SellMenuSettings.PREVIEW_SLOT,
                SellMenuItemFactory.button(
                        Material.EMERALD,
                        "§aXem và xác nhận bán",
                        List.of("§7Vật phẩm đã chọn: §f"
                                + session.getSelected().size())
                ));
        holder.setAction(
                SellMenuSettings.PREVIEW_SLOT,
                SellMenuAction.PREVIEW
        );

        inventory.setItem(SellMenuSettings.NEXT_SLOT,
                SellMenuItemFactory.button(
                        Material.ARROW,
                        "§eTrang tiếp",
                        List.of(SellMenuText.page(
                                session.getPage(),
                                (int) Math.ceil(
                                        entries.size()
                                                / (double) SellMenuSettings.PAGE_SIZE
                                )
                        ))
                ));
        holder.setAction(
                SellMenuSettings.NEXT_SLOT,
                SellMenuAction.NEXT_PAGE
        );

        return inventory;
    }

    public Inventory renderConfirm(
            Player player,
            SellMenuSession session,
            SellQuote quote
    ) {
        SellMenuHolder holder = new SellMenuHolder(
                player.getUniqueId(),
                SellMenuType.CONFIRM
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                SellMenuSettings.CONFIRM_SIZE,
                SellMenuText.title(SellMenuType.CONFIRM)
        );
        holder.bind(inventory);

        inventory.setItem(13, SellMenuItemFactory.quote(quote));

        inventory.setItem(SellMenuSettings.CONFIRM_SLOT,
                SellMenuItemFactory.button(
                        Material.LIME_CONCRETE,
                        "§aXác nhận",
                        List.of("§7Nhận: §a"
                                + MoneyFormatter.format(quote.getTotalPrice()))
                ));
        holder.setAction(
                SellMenuSettings.CONFIRM_SLOT,
                SellMenuAction.CONFIRM
        );

        inventory.setItem(SellMenuSettings.CANCEL_SLOT,
                SellMenuItemFactory.button(
                        Material.RED_CONCRETE,
                        "§cHủy",
                        List.of("§7Quay lại danh sách")
                ));
        holder.setAction(
                SellMenuSettings.CANCEL_SLOT,
                SellMenuAction.CANCEL
        );

        return inventory;
    }
                          }
