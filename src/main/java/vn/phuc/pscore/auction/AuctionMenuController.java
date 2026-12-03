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
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuctionMenuController implements Listener {

    private final PSCore plugin;
    private final AuctionListingService listingService;
    private final AuctionListingEscrowStore escrowStore;
    private final AuctionMenuRenderer renderer;

    private final Map<UUID, AuctionMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, PendingSell> pendingSells =
            new ConcurrentHashMap<>();

    private final java.util.Set<UUID> awaitingSearch =
            ConcurrentHashMap.newKeySet();

    private final Map<UUID, UUID> pendingCancellation =
            new ConcurrentHashMap<>();

    public AuctionMenuController(
            PSCore plugin,
            AuctionListingService listingService,
            AuctionListingEscrowStore escrowStore
    ) {
        this.plugin = plugin;
        this.listingService = listingService;
        this.escrowStore = escrowStore;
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
        show(player, session);
    }

    private ParsedSearch parseSearch(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        String normalized = query.toLowerCase(java.util.Locale.ROOT);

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

        return new ParsedSearch(AuctionListingFilter.ALL, query);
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
    }

    private void show(
            Player player,
            AuctionMenuSession session
    ) {
        player.openInventory(renderer.render(player, session));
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

        if (!holder.getPlayerUuid().equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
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

            case CLOSE -> {
                player.closeInventory();
                return;
            }

            case REFRESH -> {
                // Re-render the latest database state.
            }

            case LISTING -> {
                holder.getListingId(slot).ifPresent(listingId -> {
                    if (session.getMenuType()
                            == AuctionMenuType.OWN_LISTINGS) {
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

    private void beginSell(Player player) {
        ItemStack hand =
                player.getInventory().getItemInMainHand();

        if (hand.getType().isAir() || hand.getAmount() <= 0) {
            player.sendMessage(
                    "§cBạn cần cầm vật phẩm muốn bán ở tay chính."
            );
            return;
        }

        if (listingService.countActive(player.getUniqueId())
                >= AuctionListingService.NORMAL_LISTING_LIMIT) {
            player.sendMessage(
                    "§cBạn đã đạt giới hạn tin đăng AH."
            );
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
            return;
        }

        if (listingService.countActive(player.getUniqueId())
                >= AuctionListingService.NORMAL_LISTING_LIMIT) {
            player.sendMessage(
                    "§cBạn đã đạt giới hạn tin đăng AH."
            );
            return;
        }

        try {
            AuctionItemData itemData =
                    AuctionItemData.fromItemStack(original);

            UUID listingId = UUID.randomUUID();
            UUID escrowId = UUID.randomUUID();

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
                    escrowId,
                    listingId,
                    player.getUniqueId(),
                    itemData.getSerializedItem(),
                    AuctionEscrowState.HELD,
                    now,
                    now
            );

            // Listing, journal and item escrow are committed together.
            escrowStore.create(listing, escrow);

            // Remove the stack only after the database transaction succeeds.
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

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo tin đăng: "
                            + safeMessage(exception)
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
                || !listing.getSellerUuid().equals(player.getUniqueId())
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
                        "§aĐã hủy tin. Vật phẩm được chuyển vào kho claim an toàn."
                );
                player.sendMessage(
                        "§7Giao diện nhận vật phẩm sẽ được nối ở Batch 12."
                );
            } else {
                player.sendMessage(
                        "§cTin đã thay đổi hoặc không còn hoạt động."
                );
            }

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể hủy tin: "
                            + safeMessage(exception)
            );
        }

        refresh(player);
    }

    private void showListingInformation(
            Player player,
            UUID listingId
    ) {
        listingService.findListing(listingId).ifPresentOrElse(
                listing -> {
                    player.sendMessage("§6===== Tin đăng AH =====");

                    player.sendMessage(
                            "§7Vật phẩm: §f"
                                    + AuctionMenuText.materialName(
                                            listing.getItemData()
                                                    .getMaterialKey()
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
                            "§7Mã tin: §f" + listing.getListingId()
                    );

                    player.sendMessage(
                            "§7Chức năng mua sẽ được nối ở Batch 12."
                    );
                },
                () -> player.sendMessage(
                        "§cTin đăng không còn tồn tại."
                )
        );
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
