package vn.phuc.pscore.auction.order.delivery;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class OrderItemRequirement {

    private final String materialKey;
    private final Map<String, Integer> requiredEnchantments;

    public OrderItemRequirement(
            String materialKey,
            Map<String, Integer> requiredEnchantments
    ) {
        if (materialKey == null || materialKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Material key is required."
            );
        }

        String normalized = materialKey.trim().toLowerCase(Locale.ROOT);

        if (!normalized.matches("[a-z0-9_.:-]+")) {
            throw new IllegalArgumentException(
                    "Invalid material key."
            );
        }

        this.materialKey = normalized;

        Map<String, Integer> enchantments = new LinkedHashMap<>();

        if (requiredEnchantments != null) {
            requiredEnchantments.forEach((key, level) -> {
                if (key == null || key.isBlank()
                        || level == null || level <= 0) {
                    throw new IllegalArgumentException(
                            "Invalid required enchantment."
                    );
                }

                enchantments.put(
                        key.trim().toLowerCase(Locale.ROOT),
                        level
                );
            });
        }

        this.requiredEnchantments = Map.copyOf(enchantments);
    }

    public static OrderItemRequirement materialOnly(String materialKey) {
        return new OrderItemRequirement(materialKey, Map.of());
    }

    public String getMaterialKey() {
        return materialKey;
    }

    public Map<String, Integer> getRequiredEnchantments() {
        return requiredEnchantments;
    }

    public boolean requiresEnchantments() {
        return !requiredEnchantments.isEmpty();
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof OrderItemRequirement other)) return false;

        return materialKey.equals(other.materialKey)
                && requiredEnchantments.equals(other.requiredEnchantments);
    }

    @Override
    public int hashCode() {
        return Objects.hash(materialKey, requiredEnchantments);
    }
}
