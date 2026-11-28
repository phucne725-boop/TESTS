package vn.phuc.pscore.auth;

import java.util.Objects;

public record PaperDialogInputSpec(
        String id,
        String label,
        String placeholder,
        int maximumLength,
        boolean required,
        boolean password
) {
    public PaperDialogInputSpec {
        Objects.requireNonNull(id);
        Objects.requireNonNull(label);
        Objects.requireNonNull(placeholder);

        if (!id.matches("[a-zA-Z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Invalid input ID.");
        }

        if (maximumLength < 1 || maximumLength > 128) {
            throw new IllegalArgumentException(
                    "Maximum input length must be 1-128."
            );
        }
    }
}
