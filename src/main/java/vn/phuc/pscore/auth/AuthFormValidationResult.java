
package vn.phuc.pscore.auth;

import java.util.Objects;

public record AuthFormValidationResult(
        boolean valid,
        String message
) {

    public AuthFormValidationResult {
        Objects.requireNonNull(message);
    }

    public static AuthFormValidationResult success() {
        return new AuthFormValidationResult(
                true,
                "Dữ liệu hợp lệ."
        );
    }

    public static AuthFormValidationResult failure(
            String message
    ) {
        return new AuthFormValidationResult(
                false,
                message
        );
    }
}
