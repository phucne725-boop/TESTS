package vn.phuc.pscore.auth;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record PaperDialogActiveForm(
        UUID playerId,
        AuthFormType formType,
        Instant openedAt
) {

    public PaperDialogActiveForm {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(formType);
        Objects.requireNonNull(openedAt);
    }
}
