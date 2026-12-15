package vn.phuc.pscore.kit;

import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.PSCore;

/** Prevents placing End Crystals anywhere on the server. */
public final class EndCrystalProtectionModule
        implements PSCore.FeatureModule, Listener {

    @Override
    public void enable(PSCore plugin) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.END_CRYSTAL) {
            return;
        }

        event.setCancelled(true);
        event.getPlayer().sendMessage(
                "§cMáy chủ đã tắt chức năng đặt End Crystal ở mọi thế giới."
        );
    }
        }
