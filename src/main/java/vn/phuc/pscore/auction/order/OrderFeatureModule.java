package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleLimitService;
import vn.phuc.pscore.role.RoleService;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryMatcher;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryService;
import vn.phuc.pscore.auction.order.delivery.SqliteOrderDeliveryRepository;

import java.util.Objects;

public final class OrderFeatureModule
        implements PSCore.FeatureModule {

    private OrderMenuController controller;
    private BukkitTask maintenanceTask;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        RoleLimitService roleLimits = new RoleLimitService(
                plugin.requireFeature(RoleService.class)
        );

        OrderService orderService = new OrderService(
                new SqliteOrderRepository(
                        plugin.getDatabaseManager()
                ),
                OrderMenuRenderer.PAGE_SIZE,
                roleLimits
        );

        OrderDeliveryService deliveryService =
                new OrderDeliveryService(
                        new SqliteOrderDeliveryRepository(
                                plugin.getDatabaseManager()
                        ),
                        new OrderDeliveryMatcher(),
                        orderService
                );

        /*
         * Khôi phục trạng thái trước khi chạy kiểm tra hết hạn.
         * Đơn có delivery chưa được xử lý sẽ không bị hoàn escrow tự động.
         */
        try {
            deliveryService.recoverPending();

        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "Could not recover pending order deliveries.",
                    exception
            );
        }

        int expired = orderService.expireDueOrders(
                System.currentTimeMillis()
        );

        if (expired > 0) {
            plugin.getLogger().info(
                    "Expired and refunded "
                            + expired
                            + " player orders."
            );
        }

        controller = new OrderMenuController(
                plugin,
                orderService,
                deliveryService
        );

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

        command.setExecutor(
                new OrderCommand(controller)
        );

        maintenanceTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> runMaintenance(
                        plugin,
                        orderService,
                        deliveryService
                ),
                6000L,
                6000L
        );

        plugin.getLogger().info(
                "Order House module enabled."
        );
    }

    private void runMaintenance(
            PSCore plugin,
            OrderService orderService,
            OrderDeliveryService deliveryService
    ) {
        try {
            deliveryService.recoverPending();

            int expired = orderService.expireDueOrders(
                    System.currentTimeMillis()
            );

            if (expired > 0) {
                plugin.getLogger().info(
                        "Expired and refunded "
                                + expired
                                + " player orders."
                );
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().severe(
                    "Order maintenance failed: "
                            + exception.getMessage()
            );

            plugin.getLogger().log(
                    java.util.logging.Level.SEVERE,
                    "Order maintenance stack trace",
                    exception
            );
        }
    }

    @Override
    public void disable() {
        if (maintenanceTask != null) {
            maintenanceTask.cancel();
            maintenanceTask = null;
        }

        if (controller != null) {
            controller.shutdown();
            controller = null;
        }
    }
    }
