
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
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.escrow.AuctionEscrowRecord;
import vn.phuc.pscore.auction.escrow.AuctionEscrowState;
import vn.phuc.pscore.auction.escrow.AuctionListingEscrowStore;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseRequest;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseResult;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseService;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseStatus;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;
import vn.phuc.pscore.sound.SoundCue;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuctionMenuController implements Listener {

    private final PSCore plugin;
    private final AuctionListingService listingService;
    private final AuctionListingEscrowStore escrowStore;
    private final AuctionPurchaseService purchaseService;
    private final AuctionMenuRenderer renderer;

    private final Map<UUID, AuctionMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, PendingSell> pendingSells =
            new ConcurrentHashMap<>();

    private final java.util.Set<UUID> awaitingSearch =
            ConcurrentHashMap.newKeySet();

    private final Map<UUID, UUID> pendingCancellation =
            new ConcurrentHashMap<>();

    private final Map<UUID, UUID> pendingPurchases =
            new ConcurrentHashMap<>();

    public AuctionMenuController(
            PSCore plugin,
            AuctionListingService listingService,
            AuctionListingEscrowStore escrowStore,
            AuctionPurchaseService purchaseService
    ) {
        this.plugin = plugin;
        this.listingService = listingService;
        this.escrowStore = escrowStore;
        this.purchaseService = purchaseService;
        this.renderer = new AuctionMenuRenderer(listingService);
    }

    public void open(Player player) {
        open(player, "");
    }

    public void open(Player player, String initialSearchQuery) {
        ParsedSearch parsed = parseSearch(initialSearchQuery);

        AuctionMenuSession session = new AuctionMenuSession(
                player.getUniqueId(),
                parsed.query()
        );

        while (session.getFilter() != parsed.filter()) {
            session.nextFilter();
        }

        sessions.put(player.getUniqueId(), session);

        plugin.getSoundService().play(
                player,
                SoundCue.GUI_OPEN
        );

        show(player, session);
    }

    private ParsedSearch parseSearch(String rawQuery) {
        String query = rawQuery == null
                ? ""
                : rawQuery.trim();

        String normalized = query.toLowerCase(
                java.util.Locale.ROOT
        );

        String[] prefixes = {
                "single item",
                "single",
                "stack",
                "non-stack",
                "nonstack",
                "non stack",
                "shulker"
        };

        for (String prefix : prefixes) {
            if (normalized.equals(prefix)
                    || normalized.startsWith(prefix + " ")) {

                AuctionListingFilter filter = switch (prefix) {
                    case "single", "single item" ->
                            AuctionListingFilter.SINGLE_ITEM;

                    case "stack" ->
                            AuctionListingFilter.STACK;

                    case "non-stack", "nonstack", "non stack" ->
                            AuctionListingFilter.NON_STACKABLE;

                    case "shulker" ->
                            AuctionListingFilter.SHULKER;

                    default ->
                            AuctionListingFilter.ALL;
                };

                String remainder = query.length() == prefix.length()
                        ? ""
                        : query.substring(prefix.length()).trim();

                return new ParsedSearch(filter, remainder);
            }
        }

        return new ParsedSearch(
                AuctionListingFilter.ALL,
                query
        );
    }

    public void refresh(Player player) {
        AuctionMenuSession session =
                sessions.get(player.getUniqueId());

        if (session != null) {
            show(player, session);
        }
    }

    public void shutdown() {
        sessions.clear();
        pendingSells.clear();
        awaitingSearch.clear();
        pendingCancellation.clear();
        pendingPurchases.clear();
    }

    private void show(
            Player player,
            AuctionMenuSession session
    ) {
        player.openInventory(
                renderer.render(player, session)
        );
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof AuctionMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getClickedInventory() != top
                || !holder.getPlayerUuid().equals(
                        player.getUniqueId()
                )) {
            return;
        }

        AuctionMenuSession session =
                sessions.get(player.getUniqueId());

        if (session == null) {
            return;
        }

        int slot = event.getRawSlot();

        holder.getAction(slot).ifPresent(action -> {
            plugin.getSoundService().play(
                    player,
                    SoundCue.GUI_CLICK
            );

            handleAction(
                    player,
                    session,
                    holder,
                    slot,
                    action
            );
        });
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof AuctionMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        String message = event.getMessage().trim();

        PendingSell pendingSell = pendingSells.remove(playerId);

        if (pendingSell != null) {
            event.setCancelled(true);

            Bukkit.getScheduler().runTask(
                    plugin,
                    () -> completeSell(player, pendingSell, message)
            );
            return;
        }

        if (awaitingSearch.remove(playerId)) {
            event.setCancelled(true);

            Bukkit.getScheduler().runTask(
                    plugin,
                    () -> completeSearch(player, message)
            );
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        sessions.remove(playerId);
        pendingSells.remove(playerId);
        awaitingSearch.remove(playerId);
        pendingCancellation.remove(playerId);
        pendingPurchases.remove(playerId);
    }

    private void handleAction(
            Player player,
            AuctionMenuSession session,
            AuctionMenuHolder holder,
            int slot,
            AuctionMenuAction action
    ) {
        switch (action) {
            case PREVIOUS_PAGE ->
                    session.previousPage();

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

            case CHANGE_FILTER -> {
                session.setMenuType(
                        AuctionMenuType.PUBLIC_LISTINGS
                );
                session.nextFilter();
            }

            case CHANGE_SORT -> {
                session.setMenuType(
                        AuctionMenuType.PUBLIC_LISTINGS
                );
                session.nextSortOrder();
            }

            case SEARCH -> {
                session.setMenuType(
                        AuctionMenuType.PUBLIC_LISTINGS
                );

                awaitingSearch.add(player.getUniqueId());
                player.closeInventory();

                player.sendMessage(
                        "§eNhập tên vật phẩm cần tìm. "
                                + "Nhập §chuy§e để hủy."
                );
                return;
            }

            case OWN_LISTINGS -> {
                session.setMenuType(
                        session.getMenuType()
                                == AuctionMenuType.OWN_LISTINGS
                                ? AuctionMenuType.PUBLIC_LISTINGS
                                : AuctionMenuType.OWN_LISTINGS
                );
            }

            case SELL_LISTING -> {
                beginSell(player);
                return;
            }

            case TOGGLE_QUICK_BUY -> {
                session.toggleQuickBuy();

                player.sendMessage(
                        session.isQuickBuyEnabled()
                                ? "§aQuick Buy đã bật."
                                : "§eQuick Buy đã tắt."
                );
            }

            case CLOSE -> {
                player.closeInventory();
                return;
            }

            case REFRESH -> {
                // Render lại dữ liệu mới nhất từ SQLite.
            }

            case LISTING -> {
                holder.getListingId(slot).ifPresent(listingId -> {
                    if (session.getMenuType()
                            == AuctionMenuType.OWN_LISTINGS) {
                        handleOwnListingClick(player, listingId);
                    } else {
                        showListingInformation(
                                player,
                                listingId,
                                session
                        );
                    }
                });
                return;
            }
        }

        show(player, session);
    }

    private void beginSell(Player player) {
        ItemStack hand =
                player.getInventory().getItemInMainHand();

        if (hand.getType().isAir() || hand.getAmount() <= 0) {
            player.sendMessage(
                    "§cBạn cần cầm vật phẩm muốn bán ở tay chính."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        int limit = listingService.getListingLimit(
                player.getUniqueId()
        );

        if (listingService.countActive(player.getUniqueId()) >= limit) {
            player.sendMessage(
                    "§cBạn đã đạt giới hạn "
                            + limit + " tin đăng AH."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        pendingSells.put(
                player.getUniqueId(),
                new PendingSell(hand)
        );

        player.closeInventory();

        player.sendMessage(
                "§eNhập giá cho toàn bộ stack. Ví dụ: 150k hoặc 2m."
        );
        player.sendMessage("§7Nhập §chuy§7 để hủy.");
    }

    private void completeSell(
            Player player,
            PendingSell pending,
            String input
    ) {
        if (!player.isOnline()) {
            return;
        }

        if (isCancel(input)) {
            player.sendMessage("§cĐã hủy đăng bán.");
            return;
        }

        final Money price;

        try {
            price = MoneyParser.parsePositive(input);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cGiá không hợp lệ. Mở /ah để thử lại."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        ItemStack currentHand =
                player.getInventory().getItemInMainHand();

        ItemStack original = pending.item();

        if (currentHand.getType().isAir()
                || currentHand.getAmount() != original.getAmount()
                || !currentHand.isSimilar(original)) {
            player.sendMessage(
                    "§cVật phẩm ở tay đã thay đổi. Chưa tạo tin đăng."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        int limit = listingService.getListingLimit(
                player.getUniqueId()
        );

        if (listingService.countActive(player.getUniqueId()) >= limit) {
            player.sendMessage(
                    "§cBạn đã đạt giới hạn " + limit + " tin đăng AH."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        try {
            AuctionItemData itemData =
                    AuctionItemData.fromItemStack(original);

            UUID listingId = UUID.randomUUID();
            long now = System.currentTimeMillis();

            AuctionListing listing = new AuctionListing(
                    listingId,
                    player.getUniqueId(),
                    itemData,
                    itemData.getAmount(),
                    price,
                    AuctionListingStatus.ACTIVE,
                    now,
                    now
            );

            AuctionEscrowRecord escrow = new AuctionEscrowRecord(
                    UUID.randomUUID(),
                    listingId,
                    player.getUniqueId(),
                    itemData.getSerializedItem(),
                    AuctionEscrowState.HELD,
                    now,
                    now
            );

            escrowStore.create(listing, escrow);

            player.getInventory().setItemInMainHand(
                    new ItemStack(Material.AIR)
            );

            player.sendMessage(
                    "§aĐã gửi vật phẩm vào kho AH và tạo tin đăng."
            );
            player.sendMessage("§7Mã tin: §f" + listingId);
            player.sendMessage(
                    "§7Giá: §e"
                            + AuctionMenuText.formatMoney(
                                    price.getAmount()
                            )
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

            AuctionMenuSession session =
                    sessions.get(player.getUniqueId());

            if (session != null) {
                show(player, session);
            }

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo tin đăng: "
                            + safeMessage(exception)
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }
    }

    private void completeSearch(Player player, String query) {
        if (!player.isOnline()) {
            return;
        }

        AuctionMenuSession session =
                sessions.get(player.getUniqueId());

        if (session == null) {
            return;
        }

        if (isCancel(query)) {
            player.sendMessage("§cĐã hủy tìm kiếm.");
            show(player, session);
            return;
        }

        if (query.length() > 64) {
            player.sendMessage(
                    "§cTừ khóa tìm kiếm tối đa 64 ký tự."
            );
            show(player, session);
            return;
        }

        session.setMenuType(
                AuctionMenuType.PUBLIC_LISTINGS
        );
        session.setSearchQuery(query);
        show(player, session);
    }

    private void handleOwnListingClick(
            Player player,
            UUID listingId
    ) {
        AuctionListing listing =
                listingService.findListing(listingId).orElse(null);

        if (listing == null
                || !listing.getSellerUuid().equals(
                        player.getUniqueId()
                )
                || !listing.isActive()) {

            pendingCancellation.remove(player.getUniqueId());

            player.sendMessage(
                    "§cTin đăng không còn khả dụng."
            );

            refresh(player);
            return;
        }

        UUID previous = pendingCancellation.put(
                player.getUniqueId(),
                listingId
        );

        if (!listingId.equals(previous)) {
            Bukkit.getScheduler().runTaskLater(
                    plugin,
                    () -> pendingCancellation.remove(
                            player.getUniqueId(),
                            listingId
                    ),
                    100L
            );

            player.sendMessage(
                    "§eNhấn lại đúng tin đăng trong 5 giây để hủy."
            );
            return;
        }

        pendingCancellation.remove(
                player.getUniqueId(),
                listingId
        );

        try {
            boolean cancelled = escrowStore.cancelToClaimable(
                    listingId,
                    player.getUniqueId(),
                    System.currentTimeMillis()
            );

            if (cancelled) {
                player.sendMessage(
                        "§aĐã hủy tin. Vật phẩm đã được chuyển vào kho claim."
                );
                plugin.getSoundService().play(
                        player,
                        SoundCue.SUCCESS
                );
            } else {
                player.sendMessage(
                        "§cTin đã thay đổi hoặc không còn hoạt động."
                );
                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );
            }

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể hủy tin: "
                            + safeMessage(exception)
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        refresh(player);
    }

    private void showListingInformation(
            Player player,
            UUID listingId,
            AuctionMenuSession session
    ) {
        AuctionListing listing =
                listingService.findListing(listingId).orElse(null);

        if (listing == null || !listing.isActive()) {
            player.sendMessage(
                    "§cTin đăng không còn khả dụng."
            );
            refresh(player);
            return;
        }

        if (listing.getSellerUuid().equals(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn không thể mua tin đăng của chính mình."
            );
            return;
        }

        if (session.isQuickBuyEnabled()) {
            purchaseListing(player, listingId);
            return;
        }

        UUID previous = pendingPurchases.put(
                player.getUniqueId(),
                listingId
        );

        if (listingId.equals(previous)) {
            pendingPurchases.remove(
                    player.getUniqueId(),
                    listingId
            );
            purchaseListing(player, listingId);
            return;
        }

        Bukkit.getScheduler().runTaskLater(
                plugin,
                () -> pendingPurchases.remove(
                        player.getUniqueId(),
                        listingId
                ),
                100L
        );

        player.sendMessage("§6===== Tin đăng AH =====");
        player.sendMessage(
                "§7Vật phẩm: §f"
                        + AuctionMenuText.materialName(
                                listing.getItemData().getMaterialKey()
                        )
        );
        player.sendMessage(
                "§7Số lượng: §f" + listing.getQuantity()
        );
        player.sendMessage(
                "§7Giá: §a"
                        + AuctionMenuText.formatMoney(
                                listing.getPrice().getAmount()
                        )
        );
        player.sendMessage(
                "§eNhấn lại cùng tin đăng trong 5 giây để mua."
        );
    }

    private void purchaseListing(
            Player player,
            UUID listingId
    ) {
        if (!player.isOnline()) {
            return;
        }

        try {
            AuctionPurchaseResult result =
                    purchaseService.purchase(
                            AuctionPurchaseRequest.create(
                                    listingId,
                                    player.getUniqueId()
                            )
                    );

            if (result.successful()) {
                player.sendMessage(
                        "§aMua vật phẩm thành công!"
                );

                if (result.record() != null) {
                    player.sendMessage(
                            "§7Đã thanh toán: §e"
                                    + AuctionMenuText.formatMoney(
                                            result.record().price()
                                    )
                    );
                }

                plugin.getSoundService().play(
                        player,
                        SoundCue.SUCCESS
                );

            } else if (result.status()
                    == AuctionPurchaseStatus.NEEDS_REVIEW
                    || result.status()
                    == AuctionPurchaseStatus.PENDING) {

                player.sendMessage(
                        "§eGiao dịch đang cần đối soát. "
                                + "Vui lòng không thử mua lại tin này."
                );
                player.sendMessage(
                        "§7Thông tin: " + result.message()
                );

            } else {
                player.sendMessage(
                        "§cKhông thể mua vật phẩm: "
                                + result.message()
                );

                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );
            }

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cGiao dịch gặp lỗi: "
                            + safeMessage(exception)
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        refresh(player);
    }

    private boolean isCancel(String input) {
        return input == null
                || input.equalsIgnoreCase("huy")
                || input.equalsIgnoreCase("cancel");
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? "lỗi không xác định"
                : message;
    }

    private record ParsedSearch(
            AuctionListingFilter filter,
            String query
    ) {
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
