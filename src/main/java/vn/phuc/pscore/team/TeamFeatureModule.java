package vn.phuc.pscore.team;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import vn.phuc.pscore.settings.SettingsAccess;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.teleport.RtpCommand;
import vn.phuc.pscore.teleport.TeleportRequestManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Complete cluster-isolated team commands, menus, chat, invitations and chest. */
public final class TeamFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor, TabCompleter {

    private static final Pattern TEAM_NAME = Pattern.compile("[A-Za-z0-9_-]{1,15}");
    private static final long INVITE_LIFETIME_MILLIS = 60_000L;
    private static final int MEMBER_PAGE_SIZE = 45;
    private static final String[] TEAM_COLORS = {
            "AQUA", "GREEN", "GOLD", "LIGHT_PURPLE", "BLUE", "RED",
            "YELLOW", "WHITE", "DARK_AQUA", "DARK_GREEN", "DARK_PURPLE", "GRAY"
    };

    private static volatile TeamFeatureModule ACTIVE;

    private PSCore plugin;
    private TeamRepository repository;
    private ClusterFeatureModule clusters;
    private RoleDisplayService roles;
    private TeleportRequestManager teleportRequests;

    private final Map<UUID, Invite> pendingInvites = new HashMap<>();
    private final Map<UUID, ChatInput> pendingInputs = new ConcurrentHashMap<>();
    private final Map<ChestKey, Inventory> sharedChests = new HashMap<>();

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.repository = new TeamRepository(plugin.getDatabaseManager());
        this.clusters = plugin.requireFeature(ClusterFeatureModule.class);
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.teleportRequests = plugin.requireFeature(RtpCommand.class)
                .getRequestManager();

        registerCommand("team");
        registerCommand("teamchat");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        ACTIVE = this;

        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshDisplay(player);
        }
        plugin.getLogger().info("Cluster-isolated Team system enabled.");
    }

    private void registerCommand(String name) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("teamchat")) {
            return teamChat(player, args);
        }

        if (args.length == 0) {
            openMain(player);
            return true;
        }

        String subcommand = args[0].toLowerCase(Locale.ROOT);
        switch (subcommand) {
            case "create" -> createTeam(player, args);
            case "invite" -> invitePlayer(player, args);
            case "accept" -> acceptPendingInvite(player);
            case "deny", "decline" -> declinePendingInvite(player);
            case "chest" -> openTeamChest(player);
            case "tphere", "tpahere" -> inviteTeamToIssuer(player);
            default -> player.sendMessage(
                    "§eDùng: /team, /team create <tên>, /team invite <người chơi>, "
                            + "/team accept, /team deny, /team chest, /team tphere, /team tpahere"
            );
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        if (command.getName().equalsIgnoreCase("teamchat")) {
            return List.of();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of(
                    "create", "invite", "accept", "deny",
                    "chest", "tphere", "tpahere"
            ).stream().filter(value -> value.startsWith(prefix)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("invite")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream()
                    .filter(target -> !(sender instanceof Player player)
                            || !player.getUniqueId().equals(target.getUniqueId()))
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        }
        return List.of();
    }

    private void createTeam(Player player, String[] args) {
        ClusterId cluster = requireCluster(player);
        if (cluster == null) {
            return;
        }
        if (args.length != 2 || !TEAM_NAME.matcher(args[1]).matches()) {
            player.sendMessage(
                    "§eTên Team dài 1–15 ký tự, chỉ gồm chữ, số, _ và -."
            );
            return;
        }
        if (repository.findByPlayer(
                cluster.key(),
                player.getUniqueId()
        ).isPresent()) {
            player.sendMessage("§cBạn đã có Team trong cụm này.");
            return;
        }
        try {
            TeamRepository.Team team = repository.create(
                    cluster.key(),
                    args[1],
                    "AQUA",
                    player.getUniqueId(),
                    player.getName()
            );
            refreshDisplay(player);
            player.sendMessage(
                    "§aĐã tạo Team §b" + team.name()
                            + "§a trong " + cluster.displayName() + "."
            );
            plugin.getSoundService().play(player, SoundCue.SUCCESS);
            openMain(player);
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cTên Team đã được sử dụng trong cụm này hoặc không thể tạo."
            );
            plugin.getLogger().warning(
                    "Could not create team for " + player.getName()
                            + ": " + exception.getMessage()
            );
        }
    }

    private void invitePlayer(Player inviter, String[] args) {
        ClusterId cluster = requireCluster(inviter);
        if (cluster == null) {
            return;
        }
        if (args.length != 2) {
            inviter.sendMessage("§eSử dụng: /team invite <người chơi>");
            return;
        }
        TeamRepository.Team team = repository.findByPlayer(
                cluster.key(),
                inviter.getUniqueId()
        ).orElse(null);
        if (team == null) {
            inviter.sendMessage("§cBạn chưa có Team trong cụm này.");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null || target.getUniqueId().equals(inviter.getUniqueId())) {
            inviter.sendMessage("§cKhông tìm thấy người chơi trực tuyến hợp lệ.");
            return;
        }
        if (clusters.getCluster(target).orElse(null) != cluster) {
            inviter.sendMessage("§cNgười chơi phải đang ở cùng cụm với bạn.");
            return;
        }
        if (repository.findByPlayer(
                cluster.key(),
                target.getUniqueId()
        ).isPresent()) {
            inviter.sendMessage("§cNgười chơi này đã có Team trong cụm.");
            return;
        }

        pendingInvites.put(target.getUniqueId(), new Invite(
                cluster.key(),
                team.teamId(),
                inviter.getUniqueId(),
                inviter.getName(),
                System.currentTimeMillis() + INVITE_LIFETIME_MILLIS
        ));
        inviter.sendMessage(
                "§aĐã gửi lời mời Team §b" + team.name()
                        + " §acho §f" + target.getName() + "§a."
        );
        target.sendMessage(
                "§eBạn được mời vào Team §b" + team.name()
                        + " §ebởi §f" + inviter.getName() + "§e."
        );
        openInvite(target, team, inviter.getName());
        plugin.getSoundService().play(target, SoundCue.TELEPORT_REQUEST);
    }

    private void inviteTeamToIssuer(Player issuer) {
        ClusterId cluster = requireCluster(issuer);
        if (cluster == null) {
            return;
        }
        TeamRepository.Team team = repository.findByPlayer(
                cluster.key(),
                issuer.getUniqueId()
        ).orElse(null);
        if (team == null) {
            issuer.sendMessage("§cBạn chưa có Team trong cụm này.");
            return;
        }

        List<Player> targets = new ArrayList<>();
        for (TeamRepository.Member member : repository.listMembers(
                cluster.key(),
                team.teamId()
        )) {
            if (member.playerId().equals(issuer.getUniqueId())) {
                continue;
            }
            Player online = Bukkit.getPlayer(member.playerId());
            if (online != null && online.isOnline()
                    && clusters.getCluster(online).orElse(null) == cluster) {
                targets.add(online);
            }
        }
        if (targets.isEmpty()) {
            issuer.sendMessage(
                    "§eKhông có thành viên nào khác đang trực tuyến trong cụm."
            );
            return;
        }
        int sent = teleportRequests.sendTeamHereRequests(issuer, targets);
        issuer.sendMessage(
                "§aĐã gửi " + sent + "/" + targets.size()
                        + " lời mời để thành viên dịch chuyển đến vị trí của bạn."
                        + " §7Mỗi người phải tự dùng /tpaccept."
        );
    }

    private boolean teamChat(Player player, String[] args) {
        ClusterId cluster = requireCluster(player);
        if (cluster == null) {
            return true;
        }
        if (args.length == 0) {
            player.sendMessage("§eSử dụng: /teamchat <nội dung>");
            return true;
        }
        TeamRepository.Team team = repository.findByPlayer(
                cluster.key(),
                player.getUniqueId()
        ).orElse(null);
        if (team == null) {
            player.sendMessage("§cBạn chưa có Team trong cụm này.");
            return true;
        }
        String message = String.join(" ", args).trim();
        if (message.isEmpty() || message.length() > 256) {
            player.sendMessage(
                    "§cTin nhắn Team phải từ 1 đến 256 ký tự."
            );
            return true;
        }
        TeamRepository.Member member = repository.findMember(
                cluster.key(),
                team.teamId(),
                player.getUniqueId()
        ).orElse(null);
        String roleLabel = roles.getRole(player)
                .map(role -> "§8[" + roles.formatRole(role) + ChatColor.RESET + "§8]")
                .orElse("§7[Player]");
        String teamLabel = color(team.color()) + "[" + team.name() + "]";
        String formatted = roleLabel + " " + teamLabel
                + " §f" + player.getName() + "§8: §f" + message;

        int recipients = 0;
        for (TeamRepository.Member teamMember : repository.listMembers(
                cluster.key(),
                team.teamId()
        )) {
            Player online = Bukkit.getPlayer(teamMember.playerId());
            if (online != null && online.isOnline()
                    && clusters.getCluster(online).orElse(null) == cluster) {
                online.sendMessage(formatted);
                recipients++;
            }
        }
        if (recipients == 0) {
            player.sendMessage("§cKhông có thành viên nào nhận được tin nhắn.");
        }
        return true;
    }

    private void openTeamChest(Player player) {
        ClusterId cluster = requireCluster(player);
        if (cluster == null) {
            return;
        }
        TeamRepository.Team team = repository.findByPlayer(
                cluster.key(),
                player.getUniqueId()
        ).orElse(null);
        if (team == null) {
            player.sendMessage("§cBạn chưa có Team trong cụm này.");
            return;
        }

        ChestKey key = new ChestKey(cluster.key(), team.teamId());
        Inventory inventory = sharedChests.computeIfAbsent(key, ignored -> {
            TeamChestHolder holder = new TeamChestHolder(key);
            Inventory created = Bukkit.createInventory(
                    holder,
                    54,
                    "§8Rương Team: §b" + team.name()
            );
            holder.bind(created);
            loadChest(created, key);
            return created;
        });
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void loadChest(Inventory inventory, ChestKey key) {
        repository.loadChest(key.clusterId(), key.teamId()).ifPresent(bytes -> {
            try (BukkitObjectInputStream input = new BukkitObjectInputStream(
                    new ByteArrayInputStream(bytes)
            )) {
                int size = input.readInt();
                if (size != 54) {
                    throw new IOException("Unexpected team chest size: " + size);
                }
                ItemStack[] contents = new ItemStack[size];
                for (int slot = 0; slot < size; slot++) {
                    Object value = input.readObject();
                    if (value instanceof ItemStack item) {
                        contents[slot] = item;
                    }
                }
                inventory.setContents(contents);
            } catch (IOException | ClassNotFoundException | RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not decode team chest "
                                + key.teamId() + ": " + exception.getMessage()
                );
            }
        });
    }

    private void saveChest(Inventory inventory, ChestKey key) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             BukkitObjectOutputStream output = new BukkitObjectOutputStream(bytes)) {
            ItemStack[] contents = inventory.getContents();
            output.writeInt(54);
            for (int slot = 0; slot < 54; slot++) {
                output.writeObject(slot < contents.length ? contents[slot] : null);
            }
            output.flush();
            repository.saveChest(key.clusterId(), key.teamId(), bytes.toByteArray());
        } catch (IOException | RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not save team chest "
                            + key.teamId() + ": " + exception.getMessage()
            );
        }
    }

    private void queueChestSave(TeamChestHolder holder) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (sharedChests.get(holder.key()) == holder.getInventory()) {
                saveChest(holder.getInventory(), holder.key());
            }
        });
    }

    private void openMain(Player player) {
        ClusterId cluster = requireCluster(player);
        if (cluster == null) {
            return;
        }
        TeamRepository.Team team = repository.findByPlayer(
                cluster.key(),
                player.getUniqueId()
        ).orElse(null);
        if (team == null) {
            TeamMenuHolder holder = new TeamMenuHolder(
                    player.getUniqueId(),
                    Screen.NO_TEAM,
                    cluster.key(),
                    null,
                    null
            );
            Inventory inventory = Bukkit.createInventory(
                    holder,
                    27,
                    "§8PS-Smp » Team"
            );
            holder.bind(inventory);
            inventory.setItem(11, item(
                    Material.NAME_TAG,
                    "§eTạo Team",
                    "§7Dùng §f/team create <tên>",
                    "§7Tên tối đa 15 ký tự."
            ));
            Invite invite = pendingInvites.get(player.getUniqueId());
            if (invite != null && invite.expiresAt() > System.currentTimeMillis()) {
                TeamRepository.Team invitedTeam = repository.findById(
                        invite.clusterId(),
                        invite.teamId()
                ).orElse(null);
                if (invitedTeam != null) {
                    inventory.setItem(15, item(
                            Material.WRITABLE_BOOK,
                            "§aCó lời mời Team",
                            "§7Nhấn để xem lời mời từ "
                                    + invite.inviterName() + "."
                    ));
                    holder.action(15, ClickAction.OPEN_INVITE);
                }
            }
            inventory.setItem(22, item(Material.BARRIER, "§cĐóng"));
            player.openInventory(inventory);
            plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
            return;
        }

        TeamMenuHolder holder = new TeamMenuHolder(
                player.getUniqueId(),
                Screen.MAIN,
                cluster.key(),
                team.teamId(),
                null
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                45,
                "§8Team » §b" + team.name()
        );
        holder.bind(inventory);
        inventory.setItem(10, item(
                Material.BEACON,
                color(team.color()) + team.name(),
                "§7Cụm: §f" + cluster.displayName(),
                "§7Mã màu: §f" + team.color(),
                "§7Thành viên: §f" + repository.listMembers(
                        cluster.key(),
                        team.teamId()
                ).size()
        ));
        inventory.setItem(12, item(
                Material.PLAYER_HEAD,
                "§bThành viên",
                "§7Xem danh sách và quyền thành viên."
        ));
        holder.action(12, ClickAction.OPEN_MEMBERS);
        inventory.setItem(14, item(
                Material.NAME_TAG,
                "§eĐổi tên Team",
                "§7Tên dài tối đa 15 ký tự."
        ));
        holder.action(14, ClickAction.RENAME);
        inventory.setItem(16, item(
                Material.WHITE_DYE,
                "§dĐổi màu Team",
                "§7Chọn màu hiển thị của Team."
        ));
        holder.action(16, ClickAction.OPEN_COLORS);
        inventory.setItem(28, item(
                Material.CHEST,
                "§6Rương Team",
                "§7Rương chung 54 ô, dùng chung trong cụm này."
        ));
        holder.action(28, ClickAction.OPEN_CHEST);
        inventory.setItem(30, item(
                Material.OAK_DOOR,
                "§cRời Team",
                "§7Xác nhận trước khi rời Team."
        ));
        holder.action(30, ClickAction.CONFIRM_LEAVE);
        inventory.setItem(40, item(Material.BARRIER, "§cĐóng"));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openInvite(Player player, TeamRepository.Team team, String inviter) {
        TeamMenuHolder holder = new TeamMenuHolder(
                player.getUniqueId(),
                Screen.INVITE,
                team.clusterId(),
                team.teamId(),
                null
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Lời mời Team » §b" + team.name()
        );
        holder.bind(inventory);
        inventory.setItem(11, item(
                Material.LIME_WOOL,
                "§aChấp nhận lời mời",
                "§7Tham gia Team §f" + team.name(),
                "§7Người mời: §f" + inviter
        ));
        holder.action(11, ClickAction.ACCEPT_INVITE);
        inventory.setItem(15, item(
                Material.RED_WOOL,
                "§cTừ chối lời mời"
        ));
        holder.action(15, ClickAction.DECLINE_INVITE);
        player.openInventory(inventory);
    }

    private void openMembers(Player player, TeamRepository.Team team, int page) {
        List<TeamRepository.Member> members = repository.listMembers(
                team.clusterId(),
                team.teamId()
        );
        int pages = Math.max(
                1,
                (members.size() + MEMBER_PAGE_SIZE - 1) / MEMBER_PAGE_SIZE
        );
        int safePage = Math.max(0, Math.min(page, pages - 1));
        TeamMenuHolder holder = new TeamMenuHolder(
                player.getUniqueId(),
                Screen.MEMBERS,
                team.clusterId(),
                team.teamId(),
                null
        );
        holder.page(safePage);
        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8Thành viên Team §7(" + (safePage + 1) + "/" + pages + ")"
        );
        holder.bind(inventory);
        int start = safePage * MEMBER_PAGE_SIZE;
        for (int index = start;
             index < Math.min(members.size(), start + MEMBER_PAGE_SIZE);
             index++) {
            TeamRepository.Member member = members.get(index);
            int slot = index - start;
            inventory.setItem(slot, memberHead(member));
            holder.member(slot, member.playerId());
        }
        inventory.setItem(45, item(Material.ARROW, "§eTrang trước"));
        holder.action(45, ClickAction.PREVIOUS_PAGE);
        inventory.setItem(49, item(Material.BARRIER, "§cQuay lại"));
        holder.action(49, ClickAction.BACK_MAIN);
        inventory.setItem(53, item(Material.ARROW, "§eTrang sau"));
        holder.action(53, ClickAction.NEXT_PAGE);
        player.openInventory(inventory);
    }

    private void openMemberDetails(
            Player player,
            TeamRepository.Team team,
            UUID targetId
    ) {
        TeamRepository.Member target = repository.findMember(
                team.clusterId(),
                team.teamId(),
                targetId
        ).orElse(null);
        if (target == null) {
            player.sendMessage("§cThành viên này không còn trong Team.");
            openMembers(player, team, 0);
            return;
        }
        TeamMenuHolder holder = new TeamMenuHolder(
                player.getUniqueId(),
                Screen.MEMBER_DETAILS,
                team.clusterId(),
                team.teamId(),
                targetId
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Thành viên » §f" + target.playerName()
        );
        holder.bind(inventory);
        inventory.setItem(4, memberHead(target));
        if (target.role() != TeamRepository.MemberRole.OWNER
                && player.getUniqueId().equals(team.ownerId())) {
            inventory.setItem(11, item(
                    Material.BARRIER,
                    "§cKick thành viên"
            ));
            holder.action(11, ClickAction.CONFIRM_KICK);
            if (target.role() == TeamRepository.MemberRole.MEMBER) {
                inventory.setItem(13, item(
                        Material.GOLD_INGOT,
                        "§6Thăng chức Deputy"
                ));
                holder.action(13, ClickAction.CONFIRM_PROMOTE);
            }
            inventory.setItem(15, item(
                    Material.NETHER_STAR,
                    "§dChuyển quyền Owner"
            ));
            holder.action(15, ClickAction.CONFIRM_TRANSFER);
        }
        inventory.setItem(22, item(
                Material.ARROW,
                "§eQuay lại danh sách"
        ));
        holder.action(22, ClickAction.BACK_MEMBERS);
        player.openInventory(inventory);
    }

    private void openColors(Player player, TeamRepository.Team team) {
        TeamMenuHolder holder = new TeamMenuHolder(
                player.getUniqueId(),
                Screen.COLORS,
                team.clusterId(),
                team.teamId(),
                null
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Chọn màu Team"
        );
        holder.bind(inventory);
        Material[] dyes = {
                Material.LIGHT_BLUE_DYE, Material.LIME_DYE, Material.ORANGE_DYE,
                Material.PINK_DYE, Material.BLUE_DYE, Material.RED_DYE,
                Material.YELLOW_DYE, Material.WHITE_DYE, Material.CYAN_DYE,
                Material.GREEN_DYE, Material.PURPLE_DYE, Material.GRAY_DYE
        };
        for (int i = 0; i < TEAM_COLORS.length; i++) {
            int slot = 10 + i;
            inventory.setItem(slot, item(
                    dyes[i],
                    color(TEAM_COLORS[i]) + TEAM_COLORS[i],
                    "§eNhấn để chọn màu."
            ));
            holder.color(slot, TEAM_COLORS[i]);
        }
        inventory.setItem(22, item(Material.ARROW, "§eQuay lại"));
        holder.action(22, ClickAction.BACK_MAIN);
        player.openInventory(inventory);
    }

    private void openConfirm(
            Player player,
            TeamRepository.Team team,
            UUID targetId,
            ClickAction action
    ) {
        TeamMenuHolder holder = new TeamMenuHolder(
                player.getUniqueId(),
                Screen.CONFIRM,
                team.clusterId(),
                team.teamId(),
                targetId
        );
        holder.confirmAction(action);
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Xác nhận thao tác Team"
        );
        holder.bind(inventory);
        inventory.setItem(11, item(Material.LIME_WOOL, "§aXác nhận"));
        holder.action(11, ClickAction.CONFIRM_ACTION);
        inventory.setItem(15, item(Material.RED_WOOL, "§cHủy"));
        holder.action(15, ClickAction.BACK_MEMBERS);
        player.openInventory(inventory);
    }

    private void handleMenuClick(Player player, TeamMenuHolder holder, int slot) {
        ClickAction action = holder.action(slot);
        if (holder.screen() == Screen.NO_TEAM) {
            if (action == ClickAction.OPEN_INVITE) {
                Invite invite = pendingInvites.get(player.getUniqueId());
                if (invite != null) {
                    TeamRepository.Team team = repository.findById(
                            invite.clusterId(),
                            invite.teamId()
                    ).orElse(null);
                    if (team != null) {
                        openInvite(player, team, invite.inviterName());
                    }
                }
            }
            return;
        }

        TeamRepository.Team team = repository.findById(
                holder.clusterId(),
                holder.teamId()
        ).orElse(null);
        if (team == null) {
            player.sendMessage("§cTeam không còn tồn tại.");
            player.closeInventory();
            return;
        }
        if (clusters.getCluster(player).map(ClusterId::key)
                .filter(holder.clusterId()::equals).isEmpty()) {
            player.sendMessage("§cBạn không thể thao tác Team ở cụm khác.");
            player.closeInventory();
            return;
        }

        switch (holder.screen()) {
            case MAIN -> handleMainAction(player, team, action);
            case MEMBERS -> handleMemberListAction(
                    player,
                    team,
                    holder,
                    slot,
                    action
            );
            case MEMBER_DETAILS -> handleMemberDetailsAction(
                    player,
                    team,
                    holder,
                    action
            );
            case COLORS -> handleColorAction(player, team, holder, slot);
            case INVITE -> handleInviteAction(player, holder, action);
            case CONFIRM -> handleConfirmAction(player, team, holder, action);
            default -> { }
        }
    }

    private void handleMainAction(
            Player player,
            TeamRepository.Team team,
            ClickAction action
    ) {
        switch (action) {
            case OPEN_MEMBERS -> openMembers(player, team, 0);
            case RENAME -> {
                if (!isOwner(player, team)) {
                    player.sendMessage("§cChỉ Owner mới được sửa tên Team.");
                    return;
                }
                pendingInputs.put(player.getUniqueId(), new ChatInput(
                        team.clusterId(),
                        team.teamId(),
                        InputType.RENAME
                ));
                player.closeInventory();
                player.sendMessage(
                        "§eNhập tên mới cho Team trong chat. Gõ §fcancel §eđể hủy."
                );
            }
            case OPEN_COLORS -> {
                if (!isOwner(player, team)) {
                    player.sendMessage("§cChỉ Owner mới được đổi màu Team.");
                    return;
                }
                openColors(player, team);
            }
            case OPEN_CHEST -> openTeamChest(player);
            case CONFIRM_LEAVE -> openConfirm(
                    player,
                    team,
                    player.getUniqueId(),
                    ClickAction.CONFIRM_LEAVE
            );
            default -> { }
        }
    }

    private void handleMemberListAction(
            Player player,
            TeamRepository.Team team,
            TeamMenuHolder holder,
            int slot,
            ClickAction action
    ) {
        if (holder.member(slot) != null) {
            openMemberDetails(player, team, holder.member(slot));
            return;
        }
        switch (action) {
            case PREVIOUS_PAGE -> openMembers(player, team, holder.page() - 1);
            case NEXT_PAGE -> openMembers(player, team, holder.page() + 1);
            case BACK_MAIN -> openMain(player);
            default -> { }
        }
    }

    private void handleMemberDetailsAction(
            Player player,
            TeamRepository.Team team,
            TeamMenuHolder holder,
            ClickAction action
    ) {
        if (action == ClickAction.BACK_MEMBERS) {
            openMembers(player, team, 0);
            return;
        }
        if (!isOwner(player, team) || holder.targetId() == null
                || holder.targetId().equals(team.ownerId())) {
            player.sendMessage(
                    "§cChỉ Owner mới có thể quản lý thành viên khác."
            );
            return;
        }
        if (action == ClickAction.CONFIRM_KICK
                || action == ClickAction.CONFIRM_PROMOTE
                || action == ClickAction.CONFIRM_TRANSFER) {
            openConfirm(player, team, holder.targetId(), action);
        }
    }

    private void handleColorAction(
            Player player,
            TeamRepository.Team team,
            TeamMenuHolder holder,
            int slot
    ) {
        String selected = holder.color(slot);
        if (selected == null) {
            if (holder.action(slot) == ClickAction.BACK_MAIN) {
                openMain(player);
            }
            return;
        }
        if (!isOwner(player, team)) {
            player.sendMessage("§cChỉ Owner mới được đổi màu Team.");
            return;
        }
        repository.changeColor(team.clusterId(), team.teamId(), selected);
        player.sendMessage(
                "§aĐã đổi màu Team thành " + color(selected) + selected + "§a."
        );
        refreshTeamDisplay(team);
        openMain(player);
    }

    private void handleInviteAction(
            Player player,
            TeamMenuHolder holder,
            ClickAction action
    ) {
        Invite invite = pendingInvites.get(player.getUniqueId());
        if (invite == null || invite.expiresAt() <= System.currentTimeMillis()
                || !invite.teamId().equals(holder.teamId())
                || !invite.clusterId().equals(holder.clusterId())) {
            pendingInvites.remove(player.getUniqueId());
            player.sendMessage(
                    "§cLời mời Team đã hết hạn hoặc không còn hợp lệ."
            );
            openMain(player);
            return;
        }
        if (action == ClickAction.ACCEPT_INVITE) {
            acceptInvite(player, invite);
        } else if (action == ClickAction.DECLINE_INVITE) {
            declineInvite(player, invite);
        }
    }

    private void acceptPendingInvite(Player player) {
        Invite invite = pendingInvites.get(player.getUniqueId());
        if (invite == null) {
            player.sendMessage("§cBạn hiện không có lời mời Team đang chờ.");
            return;
        }
        acceptInvite(player, invite);
    }

    private void acceptInvite(Player player, Invite invite) {
        UUID playerId = player.getUniqueId();
        if (!invite.equals(pendingInvites.get(playerId))
                || invite.expiresAt() <= System.currentTimeMillis()) {
            pendingInvites.remove(playerId);
            player.sendMessage(
                    "§cLời mời Team đã hết hạn hoặc không còn hợp lệ."
            );
            openMain(player);
            return;
        }

        ClusterId current = clusters.getCluster(player).orElse(null);
        if (current == null || !current.key().equals(invite.clusterId())) {
            player.sendMessage(
                    "§cBạn phải ở đúng cụm để chấp nhận lời mời Team."
            );
            return;
        }

        TeamRepository.Team team = repository.findById(
                invite.clusterId(),
                invite.teamId()
        ).orElse(null);
        if (team == null) {
            pendingInvites.remove(playerId);
            player.sendMessage("§cTeam mời bạn không còn tồn tại.");
            openMain(player);
            return;
        }
        if (repository.findByPlayer(
                invite.clusterId(),
                playerId
        ).isPresent()) {
            pendingInvites.remove(playerId);
            player.sendMessage("§cBạn đã có Team trong cụm này.");
            openMain(player);
            return;
        }
        if (!repository.addMember(
                invite.clusterId(),
                invite.teamId(),
                playerId,
                player.getName()
        )) {
            pendingInvites.remove(playerId);
            player.sendMessage(
                    "§cBạn đã gia nhập Team khác hoặc lời mời không còn hợp lệ."
            );
            openMain(player);
            return;
        }

        pendingInvites.remove(playerId, invite);
        Player inviter = Bukkit.getPlayer(invite.inviterId());
        if (inviter != null && inviter.isOnline()) {
            inviter.sendMessage(
                    "§a" + player.getName()
                            + " đã tham gia Team §b" + team.name() + "§a."
            );
        }
        refreshDisplay(player);
        refreshTeamDisplay(team);
        player.sendMessage(
                "§aBạn đã tham gia Team §b" + team.name() + "§a."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        openMain(player);
    }

    private void declinePendingInvite(Player player) {
        Invite invite = pendingInvites.get(player.getUniqueId());
        if (invite == null) {
            player.sendMessage("§cBạn hiện không có lời mời Team đang chờ.");
            return;
        }
        declineInvite(player, invite);
    }

    private void declineInvite(Player player, Invite invite) {
        UUID playerId = player.getUniqueId();
        if (!invite.equals(pendingInvites.get(playerId))
                || invite.expiresAt() <= System.currentTimeMillis()) {
            pendingInvites.remove(playerId);
            player.sendMessage(
                    "§cLời mời Team đã hết hạn hoặc không còn hợp lệ."
            );
            openMain(player);
            return;
        }
        pendingInvites.remove(playerId, invite);
        player.sendMessage("§eBạn đã từ chối lời mời Team.");
        Player inviter = Bukkit.getPlayer(invite.inviterId());
        if (inviter != null && inviter.isOnline()) {
            inviter.sendMessage(
                    "§e" + player.getName() + " đã từ chối lời mời Team."
            );
        }
        plugin.getSoundService().play(player, SoundCue.FAILURE);
        openMain(player);
    }

    private void handleConfirmAction(
            Player player,
            TeamRepository.Team team,
            TeamMenuHolder holder,
            ClickAction action
    ) {
        if (action != ClickAction.CONFIRM_ACTION) {
            if (holder.confirmAction() == ClickAction.CONFIRM_LEAVE) {
                openMain(player);
            } else {
                openMembers(player, team, 0);
            }
            return;
        }
        UUID targetId = holder.targetId();
        switch (holder.confirmAction()) {
            case CONFIRM_LEAVE -> leaveTeam(player, team);
            case CONFIRM_KICK -> {
                if (!isOwner(player, team) || targetId == null
                        || targetId.equals(team.ownerId())) {
                    player.sendMessage(
                            "§cKhông đủ quyền thực hiện thao tác này."
                    );
                    return;
                }
                repository.removeMember(
                        team.clusterId(),
                        team.teamId(),
                        targetId
                );
                Player target = Bukkit.getPlayer(targetId);
                if (target != null) {
                    target.sendMessage(
                            "§cBạn đã bị Owner loại khỏi Team " + team.name() + "."
                    );
                    refreshDisplay(target);
                }
                player.sendMessage("§aĐã loại thành viên khỏi Team.");
                refreshTeamDisplay(team);
                openMembers(player, team, 0);
            }
            case CONFIRM_PROMOTE -> {
                if (!isOwner(player, team) || targetId == null) {
                    player.sendMessage(
                            "§cKhông đủ quyền thực hiện thao tác này."
                    );
                    return;
                }
                repository.promoteDeputy(
                        team.clusterId(),
                        team.teamId(),
                        targetId
                );
                player.sendMessage("§aĐã thăng chức thành Deputy.");
                refreshTeamDisplay(team);
                openMembers(player, team, 0);
            }
            case CONFIRM_TRANSFER -> {
                if (!isOwner(player, team) || targetId == null) {
                    player.sendMessage(
                            "§cKhông đủ quyền thực hiện thao tác này."
                    );
                    return;
                }
                repository.transferOwner(
                        team.clusterId(),
                        team.teamId(),
                        player.getUniqueId(),
                        targetId
                );
                player.sendMessage("§aĐã chuyển quyền Owner thành công.");
                Player newOwner = Bukkit.getPlayer(targetId);
                if (newOwner != null) {
                    newOwner.sendMessage(
                            "§aBạn đã trở thành Owner của Team " + team.name() + "."
                    );
                }
                refreshTeamDisplay(team);
                openMain(player);
            }
            default -> { }
        }
    }

    private void leaveTeam(Player player, TeamRepository.Team team) {
        TeamRepository.Member member = repository.findMember(
                team.clusterId(),
                team.teamId(),
                player.getUniqueId()
        ).orElse(null);
        if (member == null) {
            player.sendMessage("§cBạn không còn là thành viên Team này.");
            openMain(player);
            return;
        }
        List<TeamRepository.Member> members = repository.listMembers(
                team.clusterId(),
                team.teamId()
        );
        if (member.role() == TeamRepository.MemberRole.OWNER && members.size() > 1) {
            player.sendMessage(
                    "§cBạn phải chuyển quyền Owner cho người khác trước khi rời Team."
            );
            openMembers(player, team, 0);
            return;
        }
        if (members.size() == 1) {
            repository.deleteTeam(team.clusterId(), team.teamId());
            sharedChests.remove(new ChestKey(team.clusterId(), team.teamId()));
            player.sendMessage(
                    "§eTeam đã được giải tán vì thành viên cuối cùng rời đi."
            );
        } else {
            repository.removeMember(
                    team.clusterId(),
                    team.teamId(),
                    player.getUniqueId()
            );
            player.sendMessage("§eBạn đã rời Team.");
        }
        refreshDisplay(player);
        player.closeInventory();
    }

    private boolean isOwner(Player player, TeamRepository.Team team) {
        return team.ownerId().equals(player.getUniqueId());
    }

    private void refreshTeamDisplay(TeamRepository.Team team) {
        for (TeamRepository.Member member : repository.listMembers(
                team.clusterId(),
                team.teamId()
        )) {
            Player online = Bukkit.getPlayer(member.playerId());
            if (online != null) {
                refreshDisplay(online);
            }
        }
    }

    private void refreshDisplay(Player player) {
        if (roles != null && player != null && player.isOnline()) {
            roles.refreshPlayer(player);
        }
    }

    private ClusterId requireCluster(Player player) {
        ClusterId cluster = clusters.getCluster(player).orElse(null);
        if (cluster == null) {
            player.sendMessage(
                    "§cBạn phải chọn cụm trước khi dùng Team."
            );
        }
        return cluster;
    }

    private ItemStack memberHead(TeamRepository.Member member) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta raw = head.getItemMeta();
        if (raw instanceof SkullMeta meta) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(member.playerId());
            meta.setOwningPlayer(offline);
            String role = switch (member.role()) {
                case OWNER -> "§6Owner";
                case DEPUTY -> "§bDeputy";
                case MEMBER -> "§7Member";
            };
            meta.setDisplayName("§f" + member.playerName());
            meta.setLore(List.of(role, "§eNhấn để xem chi tiết."));
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) {
                meta.setLore(List.of(lore));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private String color(String colorName) {
        try {
            return ChatColor.valueOf(colorName.toUpperCase(Locale.ROOT)).toString();
        } catch (IllegalArgumentException exception) {
            return ChatColor.AQUA.toString();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof TeamMenuHolder holder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)
                    || !holder.viewerId().equals(player.getUniqueId())
                    || event.getClickedInventory() != top) {
                return;
            }
            plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
            handleMenuClick(player, holder, event.getRawSlot());
            return;
        }
        if (top.getHolder() instanceof TeamChestHolder holder) {
            if (event.getClickedInventory() == top || event.isShiftClick()) {
                queueChestSave(holder);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof TeamMenuHolder) {
            event.setCancelled(true);
            return;
        }
        if (top.getHolder() instanceof TeamChestHolder holder
                && event.getRawSlots().stream().anyMatch(slot -> slot < top.getSize())) {
            queueChestSave(holder);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof TeamChestHolder holder) {
            saveChest(top, holder.key());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChatInput(AsyncChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        ChatInput input = pendingInputs.get(playerId);
        if (input == null) {
            return;
        }
        event.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText()
                .serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            pendingInputs.remove(playerId);
            Player player = Bukkit.getPlayer(playerId);
            if (player == null || !player.isOnline()) {
                return;
            }
            if (message.equalsIgnoreCase("cancel")) {
                player.sendMessage("§eĐã hủy đổi tên Team.");
                return;
            }
            if (!TEAM_NAME.matcher(message).matches()) {
                player.sendMessage(
                        "§cTên Team không hợp lệ. Dùng 1–15 ký tự gồm chữ, số, _ và -."
                );
                return;
            }
            TeamRepository.Team team = repository.findById(
                    input.clusterId(),
                    input.teamId()
            ).orElse(null);
            if (team == null || !isOwner(player, team)) {
                player.sendMessage(
                        "§cBạn không còn quyền đổi tên Team này."
                );
                return;
            }
            if (!repository.rename(
                    input.clusterId(),
                    input.teamId(),
                    message
            )) {
                player.sendMessage(
                        "§cTên Team đã được sử dụng trong cụm này."
                );
                return;
            }
            TeamRepository.Team renamed = repository.findById(
                    input.clusterId(),
                    input.teamId()
            ).orElse(team);
            player.sendMessage(
                    "§aĐã đổi tên Team thành §b" + renamed.name() + "§a."
            );
            refreshTeamDisplay(renamed);
            openMain(player);
        });
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> refreshDisplay(player));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingInputs.remove(event.getPlayer().getUniqueId());
        pendingInvites.remove(event.getPlayer().getUniqueId());
        pendingInvites.entrySet().removeIf(entry ->
                entry.getValue().inviterId().equals(event.getPlayer().getUniqueId())
        );
    }

    /** Team prefix appended after a role label in player-list and chat names. */
    public static String getDisplayTag(UUID playerId) {
        TeamFeatureModule active = ACTIVE;
        if (active == null || active.repository == null || active.clusters == null) {
            return "";
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return "";
        }
        ClusterId cluster = active.clusters.getCluster(player).orElse(null);
        return cluster == null ? "" : getDisplayTag(playerId, cluster);
    }

    /** Resolve the tag for an explicit cluster, including Discord relay targets. */
    public static String getDisplayTag(UUID playerId, ClusterId cluster) {
        TeamFeatureModule active = ACTIVE;
        if (active == null || active.repository == null || cluster == null
                || !SettingsAccess.isTeamTagVisible(playerId, cluster.key())) {
            return "";
        }
        try {
            return active.repository.findByPlayer(cluster.key(), playerId)
                    .map(team -> active.color(team.color()) + "["
                            + team.name() + "]" + ChatColor.RESET)
                    .orElse("");
        } catch (RuntimeException exception) {
            active.plugin.getLogger().warning(
                    "Could not build Team display tag for "
                            + playerId + " in " + cluster.key() + ": "
                            + exception.getMessage()
            );
            return "";
        }
    }

    @Override
    public void disable() {
        if (plugin != null) {
            for (Map.Entry<ChestKey, Inventory> entry : sharedChests.entrySet()) {
                saveChest(entry.getValue(), entry.getKey());
            }
        }
        sharedChests.clear();
        pendingInputs.clear();
        pendingInvites.clear();
        if (ACTIVE == this) {
            ACTIVE = null;
        }
        teleportRequests = null;
        roles = null;
        clusters = null;
        repository = null;
        plugin = null;
    }

    private enum Screen {
        NO_TEAM, MAIN, MEMBERS, MEMBER_DETAILS, COLORS, INVITE, CONFIRM
    }

    private enum ClickAction {
        NONE, OPEN_INVITE, OPEN_MEMBERS, RENAME, OPEN_COLORS, OPEN_CHEST,
        CONFIRM_LEAVE, PREVIOUS_PAGE, NEXT_PAGE, BACK_MAIN, BACK_MEMBERS,
        ACCEPT_INVITE, DECLINE_INVITE, CONFIRM_KICK, CONFIRM_PROMOTE,
        CONFIRM_TRANSFER, CONFIRM_ACTION
    }

    private enum InputType {
        RENAME
    }

    private record Invite(
            String clusterId,
            String teamId,
            UUID inviterId,
            String inviterName,
            long expiresAt
    ) { }

    private record ChatInput(
            String clusterId,
            String teamId,
            InputType type
    ) { }

    private record ChestKey(String clusterId, String teamId) { }

    private static final class TeamMenuHolder implements InventoryHolder {
        private final UUID viewerId;
        private final Screen screen;
        private final String clusterId;
        private final String teamId;
        private final UUID targetId;
        private final Map<Integer, ClickAction> actions = new HashMap<>();
        private final Map<Integer, UUID> members = new HashMap<>();
        private final Map<Integer, String> colors = new HashMap<>();
        private Inventory inventory;
        private int page;
        private ClickAction confirmAction = ClickAction.NONE;

        private TeamMenuHolder(
                UUID viewerId,
                Screen screen,
                String clusterId,
                String teamId,
                UUID targetId
        ) {
            this.viewerId = viewerId;
            this.screen = screen;
            this.clusterId = clusterId;
            this.teamId = teamId;
            this.targetId = targetId;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private void action(int slot, ClickAction action) {
            actions.put(slot, action);
        }

        private ClickAction action(int slot) {
            return actions.getOrDefault(slot, ClickAction.NONE);
        }

        private void member(int slot, UUID playerId) {
            members.put(slot, playerId);
        }

        private UUID member(int slot) {
            return members.get(slot);
        }

        private void color(int slot, String value) {
            colors.put(slot, value);
        }

        private String color(int slot) {
            return colors.get(slot);
        }

        private void page(int page) {
            this.page = page;
        }

        private int page() {
            return page;
        }

        private void confirmAction(ClickAction action) {
            confirmAction = action;
        }

        private ClickAction confirmAction() {
            return confirmAction;
        }

        private UUID viewerId() {
            return viewerId;
        }

        private Screen screen() {
            return screen;
        }

        private String clusterId() {
            return clusterId;
        }

        private String teamId() {
            return teamId;
        }

        private UUID targetId() {
            return targetId;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class TeamChestHolder implements InventoryHolder {
        private final ChestKey key;
        private Inventory inventory;

        private TeamChestHolder(ChestKey key) {
            this.key = key;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private ChestKey key() {
            return key;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
