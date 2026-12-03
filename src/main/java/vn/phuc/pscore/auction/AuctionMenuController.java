package vn.phuc.pscore.auction;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuctionMenuController implements Listener {

    private final AuctionListingService listingService;
    private final AuctionMenuRenderer renderer;

    private final Map<UUID, AuctionMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Set<UUID> awaitingSearch =
            ConcurrentHashMap.newKeySet();

    private final Map<UUID, PendingSell> pendingSells =
            new ConcurrentHashMap<>();

    private final Map<UUID, UUID> pendingCancellation =
            new ConcurrentHashMap<>();

    public AuctionMenuController(AuctionListingService listingService) {
        this.listingService = listingService;
        this.renderer = new AuctionMenuRenderer(listingService);
    }

    public void open(Player player) {
        open(player, "");
    }

    public void open(Player player, String initialSearchQuery) {
        AuctionMenuSession session = new AuctionMenuSession(
                player.getUniqueId(),
                initialSearchQuery
        );
        sessions.put(player.getUniqueId(), session);
        show(player, session);
    }

    public void refresh(Player player) {
        AuctionMenuSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            show(player, session);
        }
    }

    public void closeSession(UUID playerUuid) {
        sessions.remove(playerUuid);
        awaitingSearch.remove(playerUuid);
        pendingSells.remove(playerUuid);
        pendingCancellation.remove(playerUuid);
    }

    public void shutdown() {
        sessions.clear();
        awaitingSearch.clear();
        pendingSells.clear();
        pendingCancellation.clear();
    }

    private void show(Player player, AuctionMenuSession session) {
        player.openInventory(renderer.render(player, session));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryView view = event.getView();
        Inventory topInventory = view.getTopInventory();

        if (!(topInventory.getHolder() instanceof AuctionMenuHolder holder)) {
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

        AuctionMenuSession session = sessions.get(player.getUniqueId());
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

    @EventHandler
    public void onSearchChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID playerUuid = player.getUniqueId();
        String input = event.getMessage().trim();

        PendingSell pendingSell = pendingSells.remove(playerUuid);
        if (pendingSell != null) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(
                    PSCore.getInstance(),
                    () -> completeSell(player, pendingSell, input)
            );
            return;
        }

        if (!awaitingSearch.remove(playerUuid)) {
            return;
        }

        event.setCancelled(true);
        Bukkit.getScheduler().runTask(
                PSCore.getInstance(),
                () -> completeSearch(player, input)
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        closeSession(event.getPlayer().getUniqueId());
    }

    private void completeSearch(Player player, String query) {
        if (!player.isOnline()) {
            return;
        }

        AuctionMenuSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }

        if (isCancelInput(query)) {
            player.sendMessage("§cĐã hủy tìm kiếm.");
            show(player, session);
            return;
        }

        session.setMenuType(AuctionMenuType.PUBLIC_LISTINGS);
        session.setSearchQuery(query);

        if (query.isBlank()) {
            player.sendMessage("§aĐã xóa từ khóa tìm kiếm.");
        } else {
            player.sendMessage("§aĐang tìm vật phẩm: §f" + query);
        }

        show(player, session);
    }

    private void beginSell(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || hand.getAmount() <= 0) {
            player.sendMessage(
                    "§cBạn cần cầm vật phẩm muốn bán ở tay chính."
            );
            return;
        }

        pendingSells.put(player.getUniqueId(), new PendingSell(hand.clone()));
        player.closeInventory();
        player.sendMessage(
                "§eNhập giá bán cho toàn bộ stack vào chat. Ví dụ: 150k hoặc 2m."
        );
        player.sendMessage("§7Nhập §chuy§7 để hủy.");
    }

    private void completeSell(
            Player player,
            PendingSell pendingSell,
            String input
    ) {
        if (!player.isOnline()) {
            return;
        }

        if (isCancelInput(input)) {
            player.sendMessage("§cĐã hủy đăng bán.");
            return;
        }

        final Money price;
        try {
            price = MoneyParser.parsePositive(input);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cGiá không hợp lệ. Hãy mở /ah và thử lại."
            );
            return;
        }

        ItemStack currentHand = player.getInventory().getItemInMainHand();
        ItemStack original = pendingSell.item();

        if (currentHand.getType().isAir()
                || currentHand.getAmount() != original.getAmount()
                || !currentHand.isSimilar(original)) {
            player.sendMessage(
                    "§cVật phẩm ở tay chính đã thay đổi. Tin đăng chưa được tạo."
            );
            return;
        }

        try {
            AuctionItemData itemData = AuctionItemData.fromItemStack(original);
            AuctionListing listing = listingService.createNormalListing(
                    player.getUniqueId(),
                    itemData,
                    price
            );

            // Chỉ xóa vật phẩm sau khi bản ghi tin đăng đã được lưu thành công.
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            player.sendMessage(
                    "§aĐã đăng bán §f"
                            + itemData.getAmount()
                            + "x "
                            + AuctionMenuText.materialName(
                                    itemData.getMaterialKey()
                            )
                            + " §avới giá §e"
                            + AuctionMenuText.formatMoney(price.getAmount())
                            + "§a."
            );
            player.sendMessage(
                    "§7Mã tin: §f" + listing.getListingId()
            );
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo tin đăng: "
                            + safeMessage(exception)
            );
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
                AuctionListingPage page = listingService.getActivePage(
                        session.getFilter(),
                        session.getSortOrder(),
                        new AuctionListingSearch(session.getSearchQuery()),
                        session.getPageIndex(),
                        AuctionMenuSettings.PAGE_SIZE
                );
                session.nextPage(page.getTotalPages());
            }

            case CHANGE_FILTER -> {
                session.setMenuType(AuctionMenuType.PUBLIC_LISTINGS);
                session.nextFilter();
            }

            case CHANGE_SORT -> {
                session.setMenuType(AuctionMenuType.PUBLIC_LISTINGS);
                session.nextSortOrder();
            }

            case REFRESH -> {
                // Chỉ vẽ lại dữ liệu mới nhất.
            }

            case CLOSE -> {
                player.closeInventory();
                return;
            }

            case SEARCH -> {
                session.setMenuType(AuctionMenuType.PUBLIC_LISTINGS);
                awaitingSearch.add(player.getUniqueId());
                player.closeInventory();
                player.sendMessage(
                        "§eNhập tên vật phẩm cần tìm vào chat."
                );
                player.sendMessage("§7Nhập §chuy§7 để hủy tìm kiếm.");
                return;
            }

            case OWN_LISTINGS -> {
                if (session.getMenuType() == AuctionMenuType.OWN_LISTINGS) {
                    session.setMenuType(AuctionMenuType.PUBLIC_LISTINGS);
                } else {
                    session.setMenuType(AuctionMenuType.OWN_LISTINGS);
                }
            }

            case SELL_LISTING -> {
                beginSell(player);
                return;
            }

            case LISTING -> {
                holder.getListingId(slot).ifPresent(listingId -> {
                    if (session.getMenuType() == AuctionMenuType.OWN_LISTINGS) {
                        handleOwnListingClick(player, listingId);
                    } else {
                        showListingInformation(player, listingId);
                    }
                });
                return;
            }
        }

        show(player, session);
    }

    private void handleOwnListingClick(Player player, UUID listingId) {
        AuctionListing listing = listingService.findListing(listingId)
                .orElse(null);

        if (listing == null
                || !listing.getSellerUuid().equals(player.getUniqueId())
                || !listing.isActive()) {
            pendingCancellation.remove(player.getUniqueId());
            player.sendMessage("§cTin đăng không còn khả dụng.");
            refresh(player);
            return;
        }

        UUID armedListing = pendingCancellation.put(
                player.getUniqueId(),
                listingId
        );

        if (listingId.equals(armedListing)) {
            pendingCancellation.remove(player.getUniqueId(), listingId);
            if (!listingService.cancel(listingId)) {
                player.sendMessage("§cKhông thể hủy tin đăng này.");
                refresh(player);
                return;
            }

            giveItemBack(player, listing.getItemData().toItemStack());
            player.sendMessage("§aĐã hủy tin đăng và trả vật phẩm cho bạn.");
            refresh(player);
            return;
        }

        Bukkit.getScheduler().runTaskLater(
                PSCore.getInstance(),
                () -> pendingCancellation.remove(player.getUniqueId(), listingId),
                100L
        );
        player.sendMessage(
                "§eNhấn lại đúng tin đăng này trong 5 giây để hủy và nhận lại vật phẩm."
        );
    }

    private void showListingInformation(Player player, UUID listingId) {
        listingService.findListing(listingId).ifPresentOrElse(listing -> {
            player.sendMessage("§6===== Tin đăng AH =====");
            player.sendMessage(
                    "§7Vật phẩm: §f"
                            + AuctionMenuText.materialName(
                                    listing.getItemData().getMaterialKey()
                            )
            );
            player.sendMessage("§7Số lượng: §f" + listing.getQuantity());
            player.sendMessage(
                    "§7Giá: §a"
                            + AuctionMenuText.formatMoney(
                                    listing.getPrice().getAmount()
                            )
            );
            player.sendMessage("§7Người bán: §f" + listing.getSellerUuid());
            player.sendMessage("§7Mã tin: §f" + listing.getListingId());
            player.sendMessage(
                    "§7Đây là bước xem thông tin; chưa phát sinh giao dịch mua."
            );
        }, () -> player.sendMessage("§cTin đăng không còn tồn tại."));
    }

    private void giveItemBack(Player player, ItemStack item) {
        Map<Integer, ItemStack> leftovers =
                player.getInventory().addItem(item);

        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(
                    player.getLocation(),
                    leftover
            );
        }
    }

    private boolean isCancelInput(String input) {
        return input == null
                || input.equalsIgnoreCase("huy")
                || input.equalsIgnoreCase("cancel");
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return "lỗi không xác định";
        }
        return message;
    }

    private record PendingSell(ItemStack item) {
        private PendingSell {
            item = item.clone();
        }

        @Override
        public ItemStack item() {
            return item.clone();
        }
    }
            }
