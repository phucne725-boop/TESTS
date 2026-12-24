
package vn.phuc.pscore.role;

import java.util.Collection;
import java.util.Locale;
import java.util.Objects;

/**
 * PS-SMP role combination rule:
 * - one primary role at most;
 * - Donater may exist beside exactly one primary role;
 * - no two non-Donater roles may be active together.
 */
public final class RoleCombinationPolicy {

    public static final String DONATER_ROLE_ID = "donater";

    private RoleCombinationPolicy() {
    }

    public static boolean canAssign(
            Collection<RoleAssignment> currentAssignments,
            String requestedRoleId
    ) {
        Objects.requireNonNull(currentAssignments, "currentAssignments");
        String requested = normalize(requestedRoleId);

        if (requested.isBlank() || requested.equals("owner")) {
            return false;
        }

        if (currentAssignments.isEmpty()) {
            return true;
        }

        if (currentAssignments.size() != 1) {
            return false;
        }

        RoleAssignment current = currentAssignments.iterator().next();
        String currentId = normalize(current.roleId());
        if (currentId.equals(requested)) {
            return false;
        }

        // The only legal two-role combination is Donater + one other role.
        return isDonater(currentId) != isDonater(requested);
    }

    public static boolean isDonater(String roleId) {
        return DONATER_ROLE_ID.equals(normalize(roleId));
    }

    public static String normalize(String roleId) {
        if (roleId == null) {
            return "";
        }
        String normalized = roleId.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("donator") ? DONATER_ROLE_ID : normalized;
    }
}
