
package vn.phuc.pscore.role;

import java.util.Locale;
import java.util.Objects;

public record RoleDefinition(
        String id,
        String displayName,
        String color,
        boolean bold,
        int priority
) {

    public RoleDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");

        id = id.trim().toLowerCase(Locale.ROOT);
        displayName = displayName.trim();
        color = color == null ? "&7" : color.trim();

        if (!id.matches("[a-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException(
                    "Invalid role id: " + id
            );
        }

        if (displayName.isBlank() || displayName.length() > 48) {
            throw new IllegalArgumentException(
                    "Invalid role display name."
            );
        }

        if (color.length() > 16) {
            throw new IllegalArgumentException(
                    "Role color is too long."
            );
        }
    }
}
