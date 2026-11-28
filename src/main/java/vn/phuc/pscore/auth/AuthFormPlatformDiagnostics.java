package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.Objects;

public final class AuthFormPlatformDiagnostics {

    private final AuthFormPlatformDetector detector;
    private final PaperDialogApiProbe paperProbe;
    private final CumulusApiProbe cumulusProbe;

    public AuthFormPlatformDiagnostics(
            AuthFormPlatformDetector detector,
            PaperDialogApiProbe paperProbe,
            CumulusApiProbe cumulusProbe
    ) {
        this.detector = Objects.requireNonNull(detector);
        this.paperProbe = Objects.requireNonNull(paperProbe);
        this.cumulusProbe = Objects.requireNonNull(cumulusProbe);
    }

    public AuthFormPlatformSupportReport inspect(Player player) {
        Instant now = Instant.now();

        if (player == null || !player.isOnline()) {
            return new AuthFormPlatformSupportReport(
                    AuthFormPlatform.UNKNOWN,
                    false,
                    false,
                    "Người chơi không hợp lệ hoặc đã ngoại tuyến.",
                    now
            );
        }

        AuthFormPlatform platform = detector.detect(player);

        if (platform == AuthFormPlatform.JAVA) {
            boolean available = paperProbe.canShowDialog(player);

            return new AuthFormPlatformSupportReport(
                    platform,
                    true,
                    available,
                    available
                            ? "Paper Dialog API sẵn sàng."
                            : "Paper Dialog API không khả dụng.",
                    now
            );
        }

        if (platform == AuthFormPlatform.BEDROCK) {
            boolean available = FloodgateApiBridge.create().isPresent()
                    && cumulusProbe.isAvailable()
                    && cumulusProbe.hasCustomFormBuilder();

            return new AuthFormPlatformSupportReport(
                    platform,
                    true,
                    available,
                    available
                            ? "Floodgate và Cumulus sẵn sàng."
                            : "Floodgate hoặc Cumulus chưa sẵn sàng.",
                    now
            );
        }

        return new AuthFormPlatformSupportReport(
                AuthFormPlatform.UNKNOWN,
                false,
                false,
                "Không xác định được nền tảng người chơi.",
                now
        );
    }
}
