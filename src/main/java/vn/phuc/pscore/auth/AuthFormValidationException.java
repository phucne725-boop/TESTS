
package vn.phuc.pscore.auth;

public final class AuthFormValidationException
        extends RuntimeException {

    public AuthFormValidationException(String message) {
        super(message);
    }

    public AuthFormValidationException(
            String message,
            Throwable cause
    ) {
        super(message, cause);
    }
}
