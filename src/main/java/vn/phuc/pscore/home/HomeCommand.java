package vn.phuc.pscore.home;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.teleport.CombatTagListener;
import vn.phuc.pscore.teleport.TeleportListener;

public final class HomeCommand implements PSCore.FeatureModule {

    private PSCore plugin;
    private HomeMenuController menuController;
    private HomeService homeService;

    public HomeCommand() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        menuController = plugin.requireFeature(HomeMenuController.class);
        homeService = menuController.getHomeService();

        register("home", this::home);
        register("sethome", this::setHome);
        register("delhome", this::deleteHome);
    }

    private void register(String name, CommandExecutor executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }
        command.setExecutor(executor);
    }

    private boolean home(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (args.length == 0) {
            menuController.open(player);
            return true;
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("rename")) {
            try {
                boolean renamed = homeService.renameHome(
                        player.getUniqueId(),
                        args[1],
                        args[2]
                );
                player.sendMessage(
                        renamed
                                ? "§aĐã đổi tên nhà thành §f" + args[2] + "§a."
                                : "§cKhông tìm thấy nhà §f" + args[1] + "§c."
                );
                menuController.open(player);
            } catch (RuntimeException exception) {
                player.sendMessage(
                        "§cKhông thể đổi tên nhà: " + exception.getMessage()
                );
            }
            return true;
        }

        if (args.length != 1) {
            player.sendMessage(
                    "§eSử dụng: /home [tên] hoặc "
                            + "/home rename <tên_cũ> <tên_mới>"
            );
            return true;
        }

        if (isInCombat(player)) {
            player.sendMessage(
                    "§cBạn không thể về nhà khi đang trong combat."
            );
            return true;
        }

        var home = homeService.find(player.getUniqueId(), args[0]);
        if (home.isEmpty()) {
            player.sendMessage(
                    "§cBạn chưa có nhà tên §f" + args[0] + "§c."
            );
            return true;
        }

        HomeLocation saved = home.get();
        World world = Bukkit.getWorld(saved.worldId());
        if (world == null) {
            world = Bukkit.getWorld(saved.worldName());
        }

        if (world == null) {
            player.sendMessage(
                    "§cThế giới chứa nhà này hiện không được tải."
            );
            return true;
        }

        TeleportListener teleport = plugin.getFeature(
                TeleportListener.class
        );
        if (teleport == null) {
            player.sendMessage(
                    "§cHệ thống dịch chuyển hiện chưa sẵn sàng."
            );
            return true;
        }

        Location destination = saved.toLocation(world);
        teleport.getCountdownService().start(
                player,
                destination,
                "nhà " + saved.homeKey()
        );
        return true;
    }

    private boolean setHome(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (args.length != 1) {
            player.sendMessage("§eSử dụng: /sethome <tên>");
            return true;
        }

        try {
            HomeLocation home = homeService.setHome(
                    player.getUniqueId(),
                    args[0],
                    player.getLocation()
            );
            player.sendMessage(
                    "§aĐã lưu nhà §f" + home.homeKey() + "§a."
            );
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể đặt nhà: " + exception.getMessage()
            );
        }
        return true;
    }

    private boolean deleteHome(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (args.length != 1) {
            player.sendMessage("§eSử dụng: /delhome <tên>");
            return true;
        }

        try {
            menuController.openDeleteConfirmation(player, args[0]);
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể mở xác nhận xóa nhà: "
                            + exception.getMessage()
            );
        }
        return true;
    }

    private boolean isInCombat(Player player) {
        CombatTagListener combat = plugin.getFeature(
                CombatTagListener.class
        );
        return combat != null
                && combat.getCombatTagService().isTagged(
                        player.getUniqueId()
                );
    }
            }
