package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.Objects;

/**
 * Registers the player order board and its expiration/refund task.
 */
public final class OrderFeatureModule implements PSCore.FeatureModule {

    private OrderMenuController controller;
    private BukkitTask expirationTask;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        OrderService service = new OrderService(
                new SqliteOrderRepository(plugin.getDatabaseManager()),
                OrderMenuRenderer.PAGE_SIZE
        );

        // Hoàn tiền các đơn đã hết hạn trước khi mở hệ thống.
        int expired = service.expireDueOrders(System.currentTimeMillis());

        if (expired > 0) {
            plugin.getLogger().info(
                    "Expired and refunded " + expired + " player orders."
            );
        }

        controller = new OrderMenuController(plugin, service);

        Bukkit.getPluginManager().registerEvents(
                controller,
                plugin
        );

        PluginCommand command = plugin.getCommand("order");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'order' is missing from plugin.yml."
            );
        }

        command.setExecutor(new OrderCommand(controller));

        // Kiểm tra đơn hết hạn định kỳ mỗi 5 phút.
        expirationTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    try {
                        service.expireDueOrders(
                                System.currentTimeMillis()
                        );
                    } catch (RuntimeException exception) {
                        plugin.getLogger().severe(
                                "Could not expire player orders: "
                                        + exception.getMessage()
                        );
                    }
                },
                6000L,
                6000L
        );

        plugin.getLogger().info("Order House module enabled.");
    }

    @Override
    public void disable() {
        if (expirationTask != null) {
            expirationTask.cancel();
            expirationTask = null;
        }

        if (controller != null) {
            controller.shutdown();
            controller = null;
        }
    }
}
