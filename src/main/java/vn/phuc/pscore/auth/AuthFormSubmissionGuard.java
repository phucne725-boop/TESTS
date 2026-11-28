
package vn.phuc.pscore.auth;

import java.util.Objects;

public final class AuthFormSubmissionGuard {

    private final AuthFormSubmissionValidator validator;

    public AuthFormSubmissionGuard(
            AuthFormSubmissionValidator validator
    ) {
        this.validator = Objects.requireNonNull(validator);
    }

    public AuthFormValidationResult check(
            AuthFormDefinition definition,
            AuthFormSubmission submission
    ) {
        if (definition == null || submission == null) {
            return AuthFormValidationResult.failure(
                    "Dữ liệu biểu mẫu không hợp lệ."
            );
        }

        return validator.validate(definition, submission);
    }
}
