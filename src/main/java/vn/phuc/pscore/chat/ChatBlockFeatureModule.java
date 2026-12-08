package vn.phuc.pscore.chat;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.Locale;
import java.util.Objects;

public final class ChatBlockFeatureModule
        implements PSCore.FeatureModule, CommandExecutor {

    private PSCore plugin;
    private ChatBlockRepository repository;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        repository = new ChatBlockRepository(
                plugin.getDatabaseManager()
        );

        ChatBlockAccess.bind(repository);

        register("block");
        register("unblock");
    }

    private void register(String name) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }

        command.setExecutor(this);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "§cLệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length != 1 || args[0].isBlank()) {
            player.sendMessage(
                    "§eSử dụng: /" + command.getName() + " <người chơi>"
            );
            return true;
        }

        try {
            ChatBlockRepository.KnownPlayer target =
                    repository.findPlayerByName(args[0]).orElse(null);

            if (target == null) {
                player.sendMessage(
                        "§cKhông tìm thấy người chơi này trong dữ liệu máy chủ."
                );
                return true;
            }

            if (target.playerId().equals(player.getUniqueId())) {
                player.sendMessage(
                        "§cBạn không thể chặn hoặc bỏ chặn chính mình."
                );
                return true;
            }

            boolean isBlock = command.getName()
                    .toLowerCase(Locale.ROOT)
                    .equals("block");

            boolean changed = isBlock
                    ? repository.block(
                            player.getUniqueId(),
                            target.playerId()
                    )
                    : repository.unblock(
                            player.getUniqueId(),
                            target.playerId()
                    );

            if (isBlock) {
                player.sendMessage(changed
                        ? "§cĐã chặn §f" + target.playerName()
                                + "§c. Hai bên không thể Pay, TPA/TPAHere hoặc nhắn tin riêng cho nhau."
                        : "§eBạn đã chặn người chơi này trước đó.");
            } else {
                player.sendMessage(changed
                        ? "§aĐã bỏ chặn §f" + target.playerName() + "§a."
                                + (repository.isBlockedEitherWay(
                                        player.getUniqueId(),
                                        target.playerId()
                                )
                                ? " §eTương tác vẫn bị chặn vì người kia còn chặn bạn."
                                : " §aHai bên có thể tương tác lại.")
                        : "§eBạn chưa chặn người chơi này.");
            }

            plugin.getSoundService().play(
                    player,
                    changed ? SoundCue.SUCCESS : SoundCue.FAILURE
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Block command failed: " + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể cập nhật danh sách chặn."
            );
        }

        return true;
    }

    @Override
    public void disable() {
        if (repository != null) {
            ChatBlockAccess.unbind(repository);
            repository = null;
        }

        plugin = null;
    }
        }
