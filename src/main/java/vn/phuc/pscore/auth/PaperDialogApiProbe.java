
package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;

public final class PaperDialogApiProbe {

    private static final String DIALOG_LIKE_CLASS =
            "net.kyori.adventure.dialog.DialogLike";

    public boolean isAvailable() {
        try {
            ClassLoader classLoader = Player.class.getClassLoader();

            Class<?> dialogLike = Class.forName(
                    DIALOG_LIKE_CLASS,
                    false,
                    classLoader
            );

            // Kiểm tra Paper/Adventure có hỗ trợ mở Dialog.
            Player.class.getMethod("showDialog", dialogLike);

            // Kiểm tra khả năng đóng Dialog.
            Player.class.getMethod("closeDialog");

            return true;

        } catch (ReflectiveOperationException | LinkageError exception) {
            return false;
        }
    }

    public boolean canShowDialog(Player player) {
        return player != null
                && player.isOnline()
                && isAvailable();
    }
}
