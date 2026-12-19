package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryMatcher;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryService;
import vn.phuc.pscore.auction.order.delivery.SqliteOrderDeliveryRepository;
import vn.phuc.pscore.role.RoleLimitService;
import vn.phuc.pscore.role.RoleService;

import java.util.Objects;

/**
 * Registers Order House, account bootstrap, recovery, expiry
 * and archive maintenance.
 */
public final class OrderFeatureModule
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private OrderMenuController controller;
    private OrderInputFormService inputForms;
    private BukkitTask maintenanceTask;

    private OrderService orderService;
    private OrderDeliveryService deliveryService;
    private OrderArchiveMaintenanceService archiveService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(
                plugin,
                "plugin"
        );

        RoleLimitService roleLimits = new RoleLimitService(
                plugin.requireFeature(RoleService.class)
        );

        orderService = new OrderService(
                new SqliteOrderRepository(
                        plugin.getDatabaseManager()
                ),
                OrderMenuRenderer.PAGE_SIZE,
                roleLimits
        );

        deliveryService = new OrderDeliveryService(
                new SqliteOrderDeliveryRepository(
                        plugin.getDatabaseManager()
                ),
                new OrderDeliveryMatcher(),
                orderService
        );

        archiveService = new OrderArchiveMaintenanceService(
                plugin.getDatabaseManager()
        );

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );

        /*
         * Make sure every online player has an Economy account before
         * the Order UI allows the player to create a paid order.
         */
        for (Player online : Bukkit.getOnlinePlayers()) {
            ensurePlayerAccount(online);
        }

        try {
            deliveryService.recoverPending();

            int archived = archiveService.archiveEligible(
                    System.currentTimeMillis()
            );

            if (archived > 0) {
                plugin.getLogger().info(
                        "Archived "
                                + archived
                                + " fully received Order(s) during startup."
                );
            }

        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "Could not recover pending Order deliveries "
                            + "and archive state.",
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

        inputForms = new OrderInputFormService(plugin);
        controller = new OrderMenuController(
                plugin,
                orderService,
                deliveryService,
                inputForms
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
                this::runMaintenance,
                600L,
                600L
        );

        plugin.getLogger().info(
                "Order House module enabled."
        );
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        ensurePlayerAccount(event.getPlayer());
    }

    private void ensurePlayerAccount(Player player) {
        try {
            plugin.getEconomyService().getOrCreateAccount(
                    player.getUniqueId(),
                    player.getName()
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not ensure Economy account for "
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );
        }
    }

    private void runMaintenance() {
        if (plugin == null
                || orderService == null
                || deliveryService == null
                || archiveService == null) {
            return;
        }

        try {
            deliveryService.recoverPending();

            long now = System.currentTimeMillis();

            int expired = orderService.expireDueOrders(now);

            if (expired > 0) {
                plugin.getLogger().info(
                        "Expired and refunded "
                                + expired
                                + " player orders."
                );
            }

            int archived = archiveService.archiveEligible(now);

            if (archived > 0) {
                plugin.getLogger().info(
                        "Archived "
                                + archived
                                + " fully delivered and fully claimed Order(s)."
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
        if (inputForms != null) {
            inputForms.shutdown();
            inputForms = null;
        }

        orderService = null;
        deliveryService = null;
        archiveService = null;
        plugin = null;
    }
        }
