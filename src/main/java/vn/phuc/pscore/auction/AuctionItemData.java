package vn.phuc.pscore.auction;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;

public final class AuctionItemData {

    private final String materialKey;
    private final byte[] serializedItem;
    private final int amount;
    private final boolean shulker;
    private final boolean nonStackable;

    public AuctionItemData(
            String materialKey,
            byte[] serializedItem,
            int amount,
            boolean shulker,
            boolean nonStackable
    ) {
        if (materialKey == null || materialKey.isBlank()) {
            throw new IllegalArgumentException("Material key is required.");
        }
        if (serializedItem == null || serializedItem.length == 0) {
            throw new IllegalArgumentException("Serialized item is required.");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be positive.");
        }

        this.materialKey = materialKey;
        this.serializedItem = Arrays.copyOf(
                serializedItem,
                serializedItem.length
        );
        this.amount = amount;
        this.shulker = shulker;
        this.nonStackable = nonStackable;
    }

    public static AuctionItemData fromItemStack(ItemStack source) {
        Objects.requireNonNull(source, "source");

        if (source.getType().isAir()) {
            throw new IllegalArgumentException("Air cannot be listed.");
        }

        ItemStack singleItem = source.clone();
        int amount = singleItem.getAmount();
        singleItem.setAmount(1);

        Material material = singleItem.getType();

        return new AuctionItemData(
                material.getKey().toString(),
                singleItem.serializeAsBytes(),
                amount,
                isShulkerMaterial(material),
                material.getMaxStackSize() <= 1
                        && !isShulkerMaterial(material)
        );
    }

    public static AuctionItemData fromSerialized(
            byte[] serializedItem,
            int amount
    ) {
        ItemStack item = ItemStack.deserializeBytes(
                Arrays.copyOf(serializedItem, serializedItem.length)
        );

        if (item.getType().isAir()) {
            throw new IllegalArgumentException(
                    "Stored auction item is invalid."
            );
        }

        Material material = item.getType();

        return new AuctionItemData(
                material.getKey().toString(),
                serializedItem,
                amount,
                isShulkerMaterial(material),
                material.getMaxStackSize() <= 1
                        && !isShulkerMaterial(material)
        );
    }

    public ItemStack toItemStack() {
        ItemStack item = ItemStack.deserializeBytes(
                Arrays.copyOf(serializedItem, serializedItem.length)
        );

        item.setAmount(amount);
        return item;
    }

    public String getMaterialKey() {
        return materialKey;
    }

    public byte[] getSerializedItem() {
        return Arrays.copyOf(
                serializedItem,
                serializedItem.length
        );
    }

    public int getAmount() {
        return amount;
    }

    public boolean isShulker() {
        return shulker;
    }

    public boolean isNonStackable() {
        return nonStackable;
    }

    private static boolean isShulkerMaterial(Material material) {
        return material.name().endsWith("SHULKER_BOX");
    }
}
