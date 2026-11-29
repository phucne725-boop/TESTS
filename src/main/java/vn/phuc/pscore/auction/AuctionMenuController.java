package vn.phuc.pscore.auction;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuctionMenuController implements Listener {

    private final AuctionListingService listingService;
    private final AuctionMenuRenderer renderer;

    private final Map<UUID, AuctionMenuSession> sessions =
            new ConcurrentHashMap<>();

    public AuctionMenuController(
            AuctionListingService listingService
    ) {
        this.listingService = listingService;
        this.renderer = new AuctionMenuRenderer(listingService);
    }

    public void open(Player player) {
        AuctionMenuSession session = new AuctionMenuSession(
                player.getUniqueId()
        );

        sessions.put(player.getUniqueId(), session);
        show(player, session);
    }

    public void refresh(Player player) {
        AuctionMenuSession session =
                sessions.get(player.getUniqueId());

        if (session != null) {
            show(player, session);
        }
    }

    public void closeSession(UUID playerUuid) {
        sessions.remove(playerUuid);
    }

    private void show(
            Player player,
            AuctionMenuSession session
    ) {
        player.openInventory(renderer.render(player, session));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryView view = event.getView();
        Inventory topInventory = view.getTopInventory();

        if (!(topInventory.getHolder()
                instanceof AuctionMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.getPlayerUuid().equals(player.getUniqueId())) {
            return;
        }

        if (event.getClickedInventory() == null
                || event.getClickedInventory() != topInventory) {
            return;
        }

        AuctionMenuSession session =
                sessions.get(player.getUniqueId());

        if (session == null) {
            return;
        }

        int slot = event.getRawSlot();

        holder.getAction(slot).ifPresent(action ->
                handleAction(player, session, holder, slot, action)
        );
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof AuctionMenuHolder) {
            event.setCancelled(true);
        }
    }

    private void handleAction(
            Player player,
            AuctionMenuSession session,
            AuctionMenuHolder holder,
            int slot,
            AuctionMenuAction action
    ) {
        switch (action) {
            case PREVIOUS_PAGE -> session.previousPage();

            case NEXT_PAGE -> {
                AuctionListingPage page =
                        listingService.getActivePage(
                                session.getFilter(),
                                session.getSortOrder(),
                                new AuctionListingSearch(
                                        session.getSearchQuery()
                                ),
                                session.getPageIndex(),
                                AuctionMenuSettings.PAGE_SIZE
                        );

                session.nextPage(page.getTotalPages());
            }

            case CHANGE_FILTER -> session.nextFilter();

            case CHANGE_SORT -> session.nextSortOrder();

            case REFRESH -> {
                // Render lại dữ liệu mới nhất.
            }

            case CLOSE -> {
                player.closeInventory();
                return;
            }

            case SEARCH -> {
                player.sendMessage(
                        "§eChức năng nhập từ khóa tìm kiếm "
                                + "sẽ được tích hợp ở phần tiếp theo."
                );
                return;
            }

            case OWN_LISTINGS -> {
                player.sendMessage(
                        "§eGiao diện quản lý tin đăng cá nhân "
                                + "sẽ được tích hợp ở phần tiếp theo."
                );
                return;
            }

            case LISTING -> {
                holder.getListingId(slot).ifPresent(listingId ->
                        player.sendMessage(
                                "§eTin đăng: §f" + listingId
                                        + " §7- Chức năng mua sẽ được "
                                        + "tích hợp ở batch sau."
                        )
                );
                return;
            }
        }

        show(player, session);
    }
}
