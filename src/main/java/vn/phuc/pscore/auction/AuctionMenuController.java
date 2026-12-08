package vn.phuc.pscore.auction;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuctionMenuController implements Listener {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final PSCore plugin;
    private final AuctionListingService listingService;
    private final AuctionListingEscrowStore escrowStore;
    private final AuctionPurchaseService purchaseService;
    private final AuctionMenuRenderer renderer;

    private final Map<UUID, AuctionMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, PendingSellPricing> pendingSellPricing =
            new ConcurrentHashMap<>();

    private final Set<UUID> processingSellPrice =
            ConcurrentHashMap.newKeySet();

    private final Set<UUID> awaitingSearch =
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

    /**
     * The command route /ah sell <price> lists only the main-hand stack.
     * It is intentionally separate from the six-slot GUI route.
     */
    public void sellHeldItem(Player player, String priceInput) {
        if (player == null || !player.isOnline()) {
            return;
        }

        final Money price;
        try {
            price = MoneyParser.parsePositive(priceInput);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cGiá không hợp lệ. Ví dụ: 100k, 1m hoặc 1b."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType().isAir() || hand.getAmount() <= 0) {
            player.sendMessage(
                    "§cBạn cần cầm vật phẩm muốn bán ở tay chính."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }
        if (vn.phuc.pscore.tool.SpecialToolExpiryGuard.isExpired(hand)) {
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            player.sendMessage("§cCông cụ đặc biệt đã hết hạn và không thể đăng bán AH.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        UUID playerId = player.getUniqueId();
        int limit = listingService.getListingLimit(playerId);
        if (listingService.countActive(playerId) >= limit) {
            player.sendMessage(
                    "§cBạn đã đạt giới hạn " + limit + " tin đăng AH."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        ItemStack itemSnapshot = hand.clone();

        try {
            AuctionListing listing = createEscrowListing(
                    playerId,
                    itemSnapshot,
                    price
            );

            // The command is handled on the server thread, so the main-hand
            // stack cannot change between the snapshot and this removal.
            player.getInventory().setItemInMainHand(
                    new ItemStack(Material.AIR)
            );

            sendListingCreated(player, listing);

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể đăng bán: " + safeMessage(exception)
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
        }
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
                    case "stack" -> AuctionListingFilter.STACK;
                    case "non-stack", "nonstack", "non stack" ->
                            AuctionListingFilter.NON_STACKABLE;
                    case "shulker" -> AuctionListingFilter.SHULKER;
                    default -> AuctionListingFilter.ALL;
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
        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory top = player.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof AuctionSellMenuHolder holder
                    && holder.getPlayerUuid().equals(player.getUniqueId())) {
                returnSellMenuItems(player, top, holder);
            }
        }

        sessions.clear();
        pendingSellPricing.clear();
        processingSellPrice.clear();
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

    private void openSellMenu(Player player) {
        AuctionSellMenuHolder holder = new AuctionSellMenuHolder(
                player.getUniqueId()
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                AuctionMenuSettings.SELL_MENU_SIZE,
                LEGACY.deserialize(AuctionMenuSettings.SELL_MENU_TITLE)
        );
        holder.bindInventory(inventory);

        ItemStack filler = AuctionMenuItemFactory.button(
                Material.GRAY_STAINED_GLASS_PANE,
                "§r",
                List.of()
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (!holder.isItemSlot(slot)
                    && slot != AuctionMenuSettings.SELL_INFO_SLOT
                    && slot != AuctionMenuSettings.SELL_CANCEL_SLOT
                    && slot != AuctionMenuSettings.SELL_CONFIRM_SLOT) {
                inventory.setItem(slot, filler.clone());
            }
        }

        inventory.setItem(
                AuctionMenuSettings.SELL_INFO_SLOT,
                AuctionMenuItemFactory.button(
                        Material.BOOK,
                        "§6Đăng tối đa 6 stack",
                        List.of(
                                "§7Đặt tối đa 6 stack vào các ô trống",
                                "§7Mỗi stack sẽ thành một tin đăng riêng",
                                "§7Sau khi xác nhận, nhập giá từng stack",
                                "§cĐóng menu để lấy lại stack chưa đăng"
                        )
                )
        );

        inventory.setItem(
                AuctionMenuSettings.SELL_CANCEL_SLOT,
                AuctionMenuItemFactory.button(
                        Material.BARRIER,
                        "§cHủy / Trở lại",
                        List.of("§7Đóng menu và trả lại vật phẩm chưa đăng")
                )
        );

        inventory.setItem(
                AuctionMenuSettings.SELL_CONFIRM_SLOT,
                AuctionMenuItemFactory.button(
                        Material.EMERALD,
                        "§aXác nhận đăng bán",
                        List.of(
                                "§7Xác nhận các stack đang đặt trong 6 ô",
                                "§7Sau đó nhập giá riêng cho từng stack"
                        )
                )
        );

        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
        player.openInventory(inventory);
    }

    private void handleSellMenuClick(
            InventoryClickEvent event,
            Player player,
            Inventory top,
            AuctionSellMenuHolder holder
    ) {
        event.setCancelled(true);

        if (!holder.getPlayerUuid().equals(player.getUniqueId())) {
            return;
        }

        if (pendingSellPricing.containsKey(player.getUniqueId())) {
            return;
        }

        Inventory clicked = event.getClickedInventory();
        if (clicked == null) {
            return;
        }

        if (clicked == top) {
            int slot = event.getRawSlot();
            if (holder.isItemSlot(slot)) {
                if (event.getClick() == ClickType.LEFT
                        || event.getClick() == ClickType.RIGHT) {
                    event.setCancelled(false);
                }
                return;
            }

            if (slot == AuctionMenuSettings.SELL_CONFIRM_SLOT) {
                beginSellPricing(player, top);
                plugin.getSoundService().play(
                        player,
                        SoundCue.GUI_CLICK
                );
                return;
            }

            if (slot == AuctionMenuSettings.SELL_CANCEL_SLOT) {
                Bukkit.getScheduler().runTask(
                        plugin,
                        () -> {
                            if (!player.isOnline()) {
                                return;
                            }
                            player.closeInventory();
                            AuctionMenuSession session =
                                    sessions.get(player.getUniqueId());
                            if (session != null) {
                                show(player, session);
                            }
                        }
                );
                plugin.getSoundService().play(
                        player,
                        SoundCue.GUI_CLICK
                );
            }
            return;
        }

        if (clicked.equals(player.getInventory()) && event.isShiftClick()) {
            ItemStack source = event.getCurrentItem();
            if (source == null || source.getType().isAir()) {
                return;
            }

            int emptySlot = findFirstEmptySellSlot(top);
            if (emptySlot < 0) {
                player.sendMessage("§cĐã đủ 6 ô đăng bán.");
                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );
                return;
            }

            top.setItem(emptySlot, source.clone());
            event.setCurrentItem(new ItemStack(Material.AIR));
            plugin.getSoundService().play(
                    player,
                    SoundCue.GUI_CLICK
            );
            return;
        }

        // Allow only ordinary left/right clicks in the lower inventory.
        // Shift-click was handled above; number-key, double-click and other
        // special click modes stay cancelled to protect the six-slot menu.
        if (clicked.equals(player.getInventory())
                && (event.getClick() == ClickType.LEFT
                || event.getClick() == ClickType.RIGHT)) {
            event.setCancelled(false);
        }
    }

    private int findFirstEmptySellSlot(Inventory inventory) {
        for (int slot : AuctionMenuSettings.SELL_ITEM_SLOTS) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) {
                return slot;
            }
        }
        return -1;
    }

    private void beginSellPricing(Player player, Inventory inventory) {
        UUID playerId = player.getUniqueId();

        List<Integer> filledSlots = new ArrayList<>();
        for (int slot : AuctionMenuSettings.SELL_ITEM_SLOTS) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && !item.getType().isAir()) {
                filledSlots.add(slot);
            }
        }

        if (filledSlots.isEmpty()) {
            player.sendMessage("§cBạn chưa đặt vật phẩm vào 6 ô đăng bán.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        int limit = listingService.getListingLimit(playerId);
        int remaining = limit - listingService.countActive(playerId);
        if (filledSlots.size() > remaining) {
            player.sendMessage(
                    "§cBạn còn " + Math.max(0, remaining)
                            + " chỗ đăng bán, nhưng đang đặt "
                            + filledSlots.size() + " stack."
            );
            player.sendMessage(
                    "§7Hãy lấy bớt vật phẩm để số stack không vượt giới hạn."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        PendingSellPricing pending = new PendingSellPricing(
                inventory,
                filledSlots
        );

        if (pendingSellPricing.putIfAbsent(playerId, pending) != null) {
            player.sendMessage("§cBạn đang có một lượt đăng bán chưa hoàn tất.");
            return;
        }

        promptCurrentSellPrice(player, pending);
    }

    private void promptCurrentSellPrice(
            Player player,
            PendingSellPricing pending
    ) {
        player.sendMessage(
                "§eNhập giá cho stack §f"
                        + (pending.getIndex() + 1)
                        + "§e/§f" + pending.getSlots().size()
                        + "§e. Giá áp dụng cho toàn bộ stack."
        );
        player.sendMessage(
                "§7Ví dụ: §f100k, 1m, 1b§7. Nhập §chuy§7 để dừng đăng bán."
        );
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (top.getHolder() instanceof AuctionSellMenuHolder sellHolder) {
            if (event.getWhoClicked() instanceof Player player) {
                handleSellMenuClick(
                        event,
                        player,
                        top,
                        sellHolder
                );
            } else {
                event.setCancelled(true);
            }
            return;
        }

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
        Inventory top = event.getView().getTopInventory();

        if (top.getHolder() instanceof AuctionSellMenuHolder holder) {
            if (!(event.getWhoClicked() instanceof Player player)
                    || !holder.getPlayerUuid().equals(player.getUniqueId())
                    || pendingSellPricing.containsKey(holder.getPlayerUuid())) {
                event.setCancelled(true);
                return;
            }

            for (int rawSlot : event.getRawSlots()) {
                if (rawSlot < top.getSize()
                        && !holder.isItemSlot(rawSlot)) {
                    event.setCancelled(true);
                    return;
                }
            }
            return;
        }

        if (top.getHolder() instanceof AuctionMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof AuctionSellMenuHolder holder)) {
            return;
        }

        if (event.getPlayer() instanceof Player player
                && holder.getPlayerUuid().equals(player.getUniqueId())) {
            returnSellMenuItems(player, top, holder);
        }
    }

    private void returnSellMenuItems(
            Player player,
            Inventory inventory,
            AuctionSellMenuHolder holder
    ) {
        UUID playerId = player.getUniqueId();
        pendingSellPricing.remove(playerId);
        processingSellPrice.remove(playerId);

        if (!holder.markItemsReturned()) {
            return;
        }

        for (int slot : AuctionMenuSettings.SELL_ITEM_SLOTS) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }

            inventory.setItem(slot, new ItemStack(Material.AIR));
            Map<Integer, ItemStack> overflow =
                    player.getInventory().addItem(item.clone());

            for (ItemStack leftover : overflow.values()) {
                player.getWorld().dropItemNaturally(
                        player.getLocation(),
                        leftover
                );
            }
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        String message = event.getMessage().trim();

        PendingSellPricing pending = pendingSellPricing.get(playerId);
        if (pending != null) {
            event.setCancelled(true);

            if (processingSellPrice.add(playerId)) {
                Bukkit.getScheduler().runTask(
                        plugin,
                        () -> {
                            try {
                                completeSellPrice(player, pending, message);
                            } finally {
                                processingSellPrice.remove(playerId);
                            }
                        }
                );
            }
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

    private void completeSellPrice(
            Player player,
            PendingSellPricing pending,
            String input
    ) {
        UUID playerId = player.getUniqueId();
        if (!player.isOnline()
                || pendingSellPricing.get(playerId) != pending) {
            return;
        }

        Inventory top = player.getOpenInventory().getTopInventory();
        if (top != pending.getInventory()
                || !(top.getHolder() instanceof AuctionSellMenuHolder holder)
                || !holder.getPlayerUuid().equals(playerId)) {
            pendingSellPricing.remove(playerId, pending);
            return;
        }

        if (isCancel(input)) {
            pendingSellPricing.remove(playerId, pending);
            player.sendMessage(
                    "§eĐã dừng lượt đăng bán. Các stack chưa đăng vẫn nằm trong menu."
            );
            return;
        }

        final Money price;
        try {
            price = MoneyParser.parsePositive(input);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(
                    "§cGiá không hợp lệ. Hãy nhập lại giá cho stack hiện tại."
            );
            return;
        }

        int slot = pending.getCurrentSlot();
        ItemStack source = top.getItem(slot);
        if (source == null || source.getType().isAir()) {
            pending.advance();
            continueOrFinishSellPricing(player, pending);
            return;
        }

        int limit = listingService.getListingLimit(playerId);
        if (listingService.countActive(playerId) >= limit) {
            pendingSellPricing.remove(playerId, pending);
            player.sendMessage(
                    "§cBạn đã đạt giới hạn " + limit
                            + " tin đăng. Stack còn lại chưa bị lấy khỏi menu."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        try {
            AuctionListing listing = createEscrowListing(
                    playerId,
                    source.clone(),
                    price
            );

            // Remove the stack from the temporary GUI only after the
            // listing and escrow have committed in one database transaction.
            top.setItem(slot, new ItemStack(Material.AIR));
            pending.advance();

            player.sendMessage(
                    "§aĐã đăng stack " + pending.getIndex()
                            + "/" + pending.getSlots().size()
                            + ". Mã tin: §f" + listing.getListingId()
            );
            plugin.getSoundService().play(player, SoundCue.SUCCESS);

            continueOrFinishSellPricing(player, pending);

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo tin đăng: " + safeMessage(exception)
            );
            player.sendMessage(
                    "§7Stack vẫn còn trong menu. Hãy nhập lại giá hoặc đóng menu để lấy lại."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
        }
    }

    private void continueOrFinishSellPricing(
            Player player,
            PendingSellPricing pending
    ) {
        if (pending.hasNext()) {
            promptCurrentSellPrice(player, pending);
            return;
        }

        pendingSellPricing.remove(player.getUniqueId(), pending);
        player.sendMessage("§aĐã hoàn tất đăng bán các stack đã xác nhận.");
        player.closeInventory();

        AuctionMenuSession session = sessions.get(player.getUniqueId());
        if (session != null && player.isOnline()) {
            show(player, session);
        }
    }

    private AuctionListing createEscrowListing(
            UUID sellerUuid,
            ItemStack source,
            Money price
    ) {
        if (vn.phuc.pscore.tool.SpecialToolExpiryGuard.isExpired(source)) {
            throw new IllegalArgumentException(
                    "Công cụ đặc biệt đã hết hạn và không thể đăng bán AH."
            );
        }
        AuctionItemData itemData = AuctionItemData.fromItemStack(source);
        UUID listingId = UUID.randomUUID();
        long now = System.currentTimeMillis();

        AuctionListing listing = new AuctionListing(
                listingId,
                sellerUuid,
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
                sellerUuid,
                itemData.getSerializedItem(),
                AuctionEscrowState.HELD,
                now,
                now
        );

        escrowStore.create(listing, escrow);
        return listing;
    }

    private void sendListingCreated(
            Player player,
            AuctionListing listing
    ) {
        player.sendMessage("§aĐã đăng bán vật phẩm thành công!");
        player.sendMessage("§7Mã tin: §f" + listing.getListingId());
        player.sendMessage(
                "§7Số lượng: §f" + listing.getQuantity()
        );
        player.sendMessage(
                "§7Giá cho cả stack: §e"
                        + AuctionMenuText.formatMoney(
                                listing.getPrice().getAmount()
                        )
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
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

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getHolder() instanceof AuctionSellMenuHolder holder
                && holder.getPlayerUuid().equals(playerId)) {
            returnSellMenuItems(player, top, holder);
        }

        sessions.remove(playerId);
        pendingSellPricing.remove(playerId);
        processingSellPrice.remove(playerId);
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
                Bukkit.getScheduler().runTask(
                        plugin,
                        () -> {
                            if (player.isOnline()) {
                                openSellMenu(player);
                            }
                        }
                );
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
                // Render current data again from SQLite.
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
            player.sendMessage("§cTin đăng không còn khả dụng.");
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

    private static final class PendingSellPricing {

        private final Inventory inventory;
        private final List<Integer> slots;
        private int index;

        private PendingSellPricing(
                Inventory inventory,
                List<Integer> slots
        ) {
            this.inventory = inventory;
            this.slots = List.copyOf(slots);
            this.index = 0;
        }

        private Inventory getInventory() {
            return inventory;
        }

        private List<Integer> getSlots() {
            return slots;
        }

        private int getIndex() {
            return index;
        }

        private int getCurrentSlot() {
            return slots.get(index);
        }

        private boolean hasNext() {
            return index < slots.size();
        }

        private void advance() {
            index++;
        }
    }
    }
