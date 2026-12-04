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
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.teleport.CombatTagListener;
import vn.phuc.pscore.teleport.TeleportListener;

import java.util.Optional;

public final class HomeCommand implements PSCore.FeatureModule {

    private PSCore plugin;
    private HomeMenuController menuController;
    private HomeService homeService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.menuController = plugin.requireFeature(
                HomeMenuController.class
        );
        this.homeService = menuController.getHomeService();

        register("home", this::home);
        register("sethome", this::setHome);
        register("delhome", this::deleteHome);
    }

    private void register(
            String name,
            CommandExecutor executor
    ) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name
                            + "' is missing from plugin.yml."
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

        if (args.length == 3
                && args[0].equalsIgnoreCase("rename")) {
            renameHome(player, args[1], args[2]);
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
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        Optional<HomeLocation> selected = homeService.find(
                player.getUniqueId(),
                args[0]
        );

        if (selected.isEmpty()) {
            player.sendMessage(
                    "§cBạn chưa có nhà tên §f" + args[0] + "§c."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        HomeLocation saved = selected.get();
        World world = Bukkit.getWorld(saved.worldId());

        if (world == null) {
            world = Bukkit.getWorld(saved.worldName());
        }

        if (world == null) {
            player.sendMessage(
                    "§cThế giới chứa nhà này hiện không được tải."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        TeleportListener teleport = plugin.getFeature(
                TeleportListener.class
        );

        if (teleport == null) {
            player.sendMessage(
                    "§cHệ thống dịch chuyển hiện chưa sẵn sàng."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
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

    private void renameHome(
            Player player,
            String oldName,
            String newName
    ) {
        try {
            boolean renamed = homeService.renameHome(
                    player.getUniqueId(),
                    oldName,
                    newName
            );

            if (renamed) {
                player.sendMessage(
                        "§aĐã đổi tên nhà thành §f"
                                + homeService.validateKey(newName)
                                + "§a."
                );
                plugin.getSoundService().play(
                        player,
                        SoundCue.SUCCESS
                );
            } else {
                player.sendMessage(
                        "§cKhông tìm thấy nhà §f" + oldName + "§c."
                );
                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );
            }

            menuController.open(player);

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể đổi tên nhà: "
                            + exception.getMessage()
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }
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
            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể đặt nhà: " + exception.getMessage()
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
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
            menuController.openDeleteConfirmation(
                    player,
                    args[0]
            );
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể mở xác nhận xóa nhà: "
                            + exception.getMessage()
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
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

    @Override
    public void disable() {
        plugin = null;
        menuController = null;
        homeService = null;
    }
    }
