package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;

public final class PaperDialogApiProbe {

    private static final String DIALOG_LIKE_CLASS =
            "io.papermc.paper.dialog.DialogLike";

    public boolean isAvailable() {
        try {
            Class<?> dialogLike = Class.forName(DIALOG_LIKE_CLASS);

            Player.class.getMethod("showDialog", dialogLike);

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
