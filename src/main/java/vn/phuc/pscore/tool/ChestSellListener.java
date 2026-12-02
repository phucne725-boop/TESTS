package vn.phuc.pscore.tool;

import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public final class ChestSellListener implements Listener {

    private final SpecialToolItemService items;
    private final ChestSellService selling;
    private final SpecialToolDurabilityService durability;

    public ChestSellListener(
            SpecialToolItemService items,
            ChestSellService selling,
            SpecialToolDurabilityService durability
    ) {
        this.items = items;
        this.selling = selling;
        this.durability = durability;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Block block = event.getClickedBlock();

        if (block == null) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();

        if (items.getType(tool) != SpecialToolType.CHEST_SELL_AXE) {
            return;
        }

        if (items.isExpired(tool)) {
            event.setCancelled(true);
            player.getInventory().setItemInMainHand(null);
            player.sendMessage("§cRìu bán rương đã hết hạn.");
            return;
        }

        BlockState state = block.getState();

        if (!(state instanceof Container container)) {
            return;
        }

        event.setCancelled(true);

        ChestSellResult result = selling.sell(player, container);

        if (!result.successful()) {
            player.sendMessage("§c" + result.message());
            return;
        }

        durability.damage(tool, player, 1);

        player.sendMessage(
                "§aĐã bán §e"
                        + result.itemAmount()
                        + " §avật phẩm với tổng giá trị §6"
                        + result.earned()
                        + "§a."
        );
    }
}
