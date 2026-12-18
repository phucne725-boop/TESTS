package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.List;
import java.util.Objects;

public final class RtpMenuController implements Listener {

    private final PSCore plugin;
    private final RtpService rtpService;

    public RtpMenuController(
            PSCore plugin,
            RtpService rtpService
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.rtpService = Objects.requireNonNull(rtpService);
    }

    public void open(Player player) {
        RtpMenuHolder holder = new RtpMenuHolder();

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                ChatColor.DARK_GREEN + "Chọn thế giới RTP"
        );

        holder.setInventory(inventory);

        ItemStack filler = item(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                List.of()
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }

        inventory.setItem(
                11,
                item(
                        Material.GRASS_BLOCK,
                        "§a§lOverworld",
                        List.of(
                                "§7Tìm vị trí an toàn ở thế giới chính.",
                                "§7Tránh dung nham, nước và vực sâu.",
                                "",
                                "§eNhấn để chọn."
                        )
                )
        );

        inventory.setItem(
                13,
                item(
                        Material.NETHERRACK,
                        "§c§lNether",
                        List.of(
                                "§7Tìm vị trí an toàn trong Nether.",
                                "§7Tìm mặt đất và khoảng trống phù hợp.",
                                "",
                                "§eNhấn để chọn."
                        )
                )
        );

        boolean endAvailable = rtpService.isWorldAvailable(
                World.Environment.THE_END
        );

        inventory.setItem(
                15,
                item(
                        endAvailable
                                ? Material.END_STONE
                                : Material.BARRIER,
                        endAvailable
                                ? "§d§lThe End"
                                : "§c§lThe End: ĐANG TẮT",
                        endAvailable
                                ? List.of(
                                        "§7Tìm vị trí an toàn ở The End.",
                                        "§7Không chọn khu vực không có mặt đất.",
                                        "",
                                        "§eNhấn để chọn."
                                )
                                : List.of(
                                        "§cThe End hiện đang bị Owner tắt.",
                                        "§7Có thể bật lại trong /info."
                                )
                )
        );

        inventory.setItem(
                22,
                item(
                        Material.BARRIER,
                        "§cĐóng",
                        List.of("§7Đóng menu RTP.")
                )
        );

        player.openInventory(inventory);

        plugin.getSoundService().play(
                player,
                SoundCue.GUI_OPEN
        );
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof RtpMenuHolder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0
                || slot >= event.getView()
                        .getTopInventory()
                        .getSize()) {
            return;
        }

        plugin.getSoundService().play(
                player,
                SoundCue.GUI_CLICK
        );

        if (slot == 22) {
            player.closeInventory();
            return;
        }

        World.Environment environment = switch (slot) {
            case 11 -> World.Environment.NORMAL;
            case 13 -> World.Environment.NETHER;
            case 15 -> World.Environment.THE_END;
            default -> null;
        };

        if (environment == null) {
            return;
        }

        if (environment == World.Environment.THE_END
                && !rtpService.isWorldAvailable(
                        World.Environment.THE_END
                )) {
            player.sendMessage(
                    "§cThe End đang bị tắt. Hãy chờ Owner bật lại."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        player.closeInventory();
        rtpService.startTeleport(player, environment);
    }

    private ItemStack item(
            Material material,
            String name,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }

    private static final class RtpMenuHolder
            implements InventoryHolder {

        private Inventory inventory;

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
    }
