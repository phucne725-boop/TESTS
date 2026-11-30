package vn.phuc.pscore.auction.order.delivery;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

public final class OrderDeliveryMatcher {

    public boolean matches(
            OrderItemRequirement requirement,
            ItemStack offeredItem
    ) {
        if (requirement == null
                || offeredItem == null
                || offeredItem.getType().isAir()) {
            return false;
        }

        String offeredKey = offeredItem.getType()
                .getKey()
                .toString();

        if (!requirement.getMaterialKey().equals(offeredKey)) {
            return false;
        }

        return hasRequiredEnchantments(
                requirement.getRequiredEnchantments(),
                offeredItem
        );
    }

    public OrderDeliveryPlan createPlan(
            OrderItemRequirement requirement,
            ItemStack offeredItem,
            int remainingQuantity
    ) {
        if (offeredItem == null || offeredItem.getType().isAir()) {
            throw new IllegalArgumentException(
                    "Offered item is invalid."
            );
        }

        if (remainingQuantity <= 0) {
            throw new IllegalArgumentException(
                    "Remaining quantity must be positive."
            );
        }

        int offered = offeredItem.getAmount();

        if (!matches(requirement, offeredItem)) {
            return new OrderDeliveryPlan(
                    false,
                    offered,
                    0,
                    offered,
                    "Item does not match this order."
            );
        }

        int accepted = Math.min(offered, remainingQuantity);
        int surplus = offered - accepted;

        return new OrderDeliveryPlan(
                true,
                offered,
                accepted,
                surplus,
                ""
        );
    }

    private boolean hasRequiredEnchantments(
            Map<String, Integer> required,
            ItemStack item
    ) {
        if (required.isEmpty()) {
            return true;
        }

        Map<Enchantment, Integer> actual =
                item.getType() == Material.ENCHANTED_BOOK
                        ? item.getItemMeta() instanceof
                            org.bukkit.inventory.meta.EnchantmentStorageMeta meta
                            ? meta.getStoredEnchants()
                            : Map.of()
                        : item.getEnchantments();

        for (Map.Entry<String, Integer> entry : required.entrySet()) {
            NamespacedKey key = NamespacedKey.fromString(entry.getKey());

            if (key == null) {
                return false;
            }

            Enchantment enchantment = Enchantment.getByKey(key);

            if (enchantment == null) {
                return false;
            }

            int actualLevel = actual.getOrDefault(enchantment, 0);

            if (actualLevel < entry.getValue()) {
                return false;
            }
        }

        return true;
    }
              }
