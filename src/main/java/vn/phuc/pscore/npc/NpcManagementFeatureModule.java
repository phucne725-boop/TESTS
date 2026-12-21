
package vn.phuc.pscore.npc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;

import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Owns persistent, cluster-specific NPCs and routes their interactions. */
public final class NpcManagementFeatureModule
        implements PSCore.FeatureModule, Listener {

    private static final String FILE_NAME = "npcs.yml";
    private static final String NPC_PATH = "npcs";

    private PSCore plugin;
    private ClusterFeatureModule clusters;
    private File file;
    private YamlConfiguration yaml;
    private NamespacedKey managedIdKey;
    private NamespacedKey typeKey;
    private NamespacedKey clusterKey;

    private final Map<String, NpcEntry> entries = new LinkedHashMap<>();
    private final Map<NpcType, Consumer<Player>> interactionHandlers =
            new EnumMap<>(NpcType.class);

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.clusters = plugin.requireFeature(ClusterFeatureModule.class);
        this.managedIdKey = new NamespacedKey(plugin, "managed_npc_id");
        this.typeKey = new NamespacedKey(plugin, "managed_npc_type");
        this.clusterKey = new NamespacedKey(plugin, "managed_npc_cluster");
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info(
                "Managed NPC system loaded: " + entries.size() + " saved NPC(s)."
        );
    }

    public void registerInteractionHandler(
            NpcType type,
            Consumer<Player> handler
    ) {
        interactionHandlers.put(
                Objects.requireNonNull(type, "type"),
                Objects.requireNonNull(handler, "handler")
        );
    }

    public void unregisterInteractionHandler(NpcType type) {
        if (type != null) {
            interactionHandlers.remove(type);
        }
    }

    public boolean addNpc(Player creator, NpcType type) {
        Objects.requireNonNull(creator, "creator");
        Objects.requireNonNull(type, "type");

        ClusterId currentCluster = clusters.getCluster(creator).orElse(null);
        if (currentCluster != type.cluster()) {
            creator.sendMessage(
                    "§cBạn phải đứng trong cụm §f"
                            + type.cluster().displayName()
                            + " §cđể đặt " + type.displayName() + "."
            );
            return false;
        }

        Location location = creator.getLocation().clone();
        World world = location.getWorld();
        if (world == null) {
            creator.sendMessage(
                    "§cKhông xác định được thế giới để đặt NPC."
            );
            return false;
        }

        String id = UUID.randomUUID().toString();
        Villager villager = world.spawn(
                location,
                Villager.class,
                entity -> configure(entity, id, type)
        );

        NpcEntry entry = new NpcEntry(
                id,
                villager.getUniqueId(),
                type,
                type.cluster(),
                world.getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch()
        );

        entries.put(id, entry);
        try {
            save();
        } catch (RuntimeException exception) {
            entries.remove(id);
            villager.remove();
            plugin.getLogger().warning(
                    "Could not save new NPC " + id + ": "
                            + exception.getMessage()
            );
            creator.sendMessage(
                    "§cKhông thể lưu NPC. NPC vừa tạo đã được gỡ để tránh mất dữ liệu."
            );
            return false;
        }

        creator.sendMessage(
                "§aĐã đặt " + type.displayName()
                        + " §atại vị trí hiện tại."
        );
        return true;
    }

    public boolean removeNpc(String id) {
        NpcEntry entry = entries.get(id);
        if (entry == null) {
            return false;
        }

        entries.remove(id);
        try {
            save();
        } catch (RuntimeException exception) {
            entries.put(id, entry);
            throw exception;
        }

        removeEntity(entry);
        return true;
    }

    public List<NpcEntry> getNpcs(ClusterId cluster) {
        if (cluster == null) {
            return List.of();
        }
        return entries.values().stream()
                .filter(entry -> entry.cluster() == cluster)
                .sorted(
                        Comparator.comparing(
                                (NpcEntry entry) -> entry.type().displayName()
                        ).thenComparing(NpcEntry::id)
                )
                .toList();
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onNpcInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Entity clicked = event.getRightClicked();
        PersistentDataContainer data =
                clicked.getPersistentDataContainer();

        String id = data.get(
                managedIdKey,
                PersistentDataType.STRING
        );
        if (id == null) {
            return;
        }

        event.setCancelled(true);

        NpcEntry entry = entries.get(id);
        if (entry == null) {
            event.getPlayer().sendMessage(
                    "§cNPC này chưa có dữ liệu quản lý. Hãy báo Owner."
            );
            return;
        }

        Player player = event.getPlayer();
        ClusterId currentCluster =
                clusters.getCluster(player).orElse(null);

        if (currentCluster != entry.cluster()) {
            player.sendMessage(
                    "§cNPC này thuộc cụm "
                            + entry.cluster().displayName() + "."
            );
            return;
        }

        Consumer<Player> handler =
                interactionHandlers.get(entry.type());

        if (handler == null) {
            player.sendMessage(
                    "§e" + entry.type().displayName()
                            + " đang được thiết lập."
            );
            return;
        }

        try {
            handler.accept(player);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "NPC interaction failed for "
                            + entry.type().key()
                            + " and player " + player.getName()
                            + ": " + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể mở chức năng NPC lúc này. Hãy thử lại sau."
            );
        }
    }

    private void configure(
            Villager villager,
            String id,
            NpcType type
    ) {
        villager.setCustomName("§6§l" + type.displayName());
        villager.setCustomNameVisible(true);
        villager.setProfession(Villager.Profession.NONE);
        villager.setAI(false);
        villager.setAware(false);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistent(true);
        villager.setRemoveWhenFarAway(false);
        villager.setCanPickupItems(false);
        villager.setCollidable(false);

        PersistentDataContainer data =
                villager.getPersistentDataContainer();

        data.set(
                managedIdKey,
                PersistentDataType.STRING,
                id
        );
        data.set(
                typeKey,
                PersistentDataType.STRING,
                type.key()
        );
        data.set(
                clusterKey,
                PersistentDataType.STRING,
                type.cluster().key()
        );
    }

    private void removeEntity(NpcEntry entry) {
        World world = Bukkit.getWorld(entry.worldName());
        if (world == null) {
            return;
        }

        int chunkX = ((int) Math.floor(entry.x())) >> 4;
        int chunkZ = ((int) Math.floor(entry.z())) >> 4;
        world.getChunkAt(chunkX, chunkZ).load();

        Entity entity = world.getEntity(entry.entityId());
        if (entity != null) {
            entity.remove();
            return;
        }

        for (Entity candidate :
                world.getChunkAt(chunkX, chunkZ).getEntities()) {
            String managedId = candidate.getPersistentDataContainer().get(
                    managedIdKey,
                    PersistentDataType.STRING
            );
            if (entry.id().equals(managedId)) {
                candidate.remove();
                return;
            }
        }
    }

    private void load() {
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            yaml = new YamlConfiguration();
            save();
            return;
        }

        yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section =
                yaml.getConfigurationSection(NPC_PATH);

        if (section == null) {
            return;
        }

        for (String id : section.getKeys(false)) {
            String path = NPC_PATH + "." + id + ".";
            NpcType type = NpcType.fromKey(
                    yaml.getString(path + "type")
            );
            ClusterId cluster = ClusterId.fromKey(
                    yaml.getString(path + "cluster")
            );
            String entityIdText =
                    yaml.getString(path + "entity-uuid");
            String worldName =
                    yaml.getString(path + "world");

            if (type == null || cluster == null
                    || type.cluster() != cluster
                    || entityIdText == null
                    || worldName == null
                    || worldName.isBlank()) {
                plugin.getLogger().warning(
                        "Skipping invalid NPC entry in "
                                + FILE_NAME + ": " + id
                );
                continue;
            }

            try {
                NpcEntry entry = new NpcEntry(
                        id,
                        UUID.fromString(entityIdText),
                        type,
                        cluster,
                        worldName,
                        yaml.getDouble(path + "x"),
                        yaml.getDouble(path + "y"),
                        yaml.getDouble(path + "z"),
                        (float) yaml.getDouble(path + "yaw"),
                        (float) yaml.getDouble(path + "pitch")
                );
                entries.put(id, entry);
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning(
                        "Skipping NPC with invalid UUID in "
                                + FILE_NAME + ": " + id
                );
            }
        }
    }

    private void save() {
        YamlConfiguration next = new YamlConfiguration();

        for (NpcEntry entry : entries.values()) {
            String path = NPC_PATH + "." + entry.id() + ".";
            next.set(
                    path + "entity-uuid",
                    entry.entityId().toString()
            );
            next.set(path + "type", entry.type().key());
            next.set(path + "cluster", entry.cluster().key());
            next.set(path + "world", entry.worldName());
            next.set(path + "x", entry.x());
            next.set(path + "y", entry.y());
            next.set(path + "z", entry.z());
            next.set(path + "yaw", entry.yaw());
            next.set(path + "pitch", entry.pitch());
        }

        try {
            next.save(file);
            yaml = next;
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not save " + FILE_NAME,
                    exception
            );
        }
    }

    @Override
    public void disable() {
        interactionHandlers.clear();
        entries.clear();
        plugin = null;
        clusters = null;
        yaml = null;
        file = null;
        managedIdKey = null;
        typeKey = null;
        clusterKey = null;
    }

    public record NpcEntry(
            String id,
            UUID entityId,
            NpcType type,
            ClusterId cluster,
            String worldName,
            double x,
            double y,
            double z,
            float yaw,
            float pitch
    ) { }
}
