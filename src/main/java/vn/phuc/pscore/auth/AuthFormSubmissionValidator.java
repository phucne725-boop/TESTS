
package vn.phuc.pscore.auth;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class AuthFormSubmissionValidator {

    public AuthFormValidationResult validate(
            AuthFormDefinition definition,
            AuthFormSubmission submission
    ) {
        if (definition == null || submission == null) {
            return AuthFormValidationResult.failure(
                    "Dữ liệu gửi lên không hợp lệ."
            );
        }

        if (definition.type() != submission.getType()) {
            return AuthFormValidationResult.failure(
                    "Loại biểu mẫu không khớp."
            );
        }

        Set<String> allowedFields = new HashSet<>();

        for (AuthFormField field : definition.fields()) {
            allowedFields.add(field.id());
        }

        Set<String> submittedFields = submission.getFieldIds();

        if (!allowedFields.containsAll(submittedFields)) {
            return AuthFormValidationResult.failure(
                    "Biểu mẫu chứa trường dữ liệu không hợp lệ."
            );
        }

        for (AuthFormField field : definition.fields()) {
            if (!submission.hasField(field.id())) {
                if (field.required()) {
                    return AuthFormValidationResult.failure(
                            "Bạn chưa nhập đầy đủ thông tin."
                    );
                }

                continue;
            }

            char[] value = submission.getSecret(field.id());

            try {
                if (field.required() && value.length == 0) {
                    return AuthFormValidationResult.failure(
                            "Bạn chưa nhập đầy đủ thông tin."
                    );
                }

                if (!AuthFormFieldRules.isValidSecretLength(
                        value,
                        field.maxLength()
                )) {
                    return AuthFormValidationResult.failure(
                            "Nội dung nhập vượt quá giới hạn."
                    );
                }

            } finally {
                Arrays.fill(value, '\0');
            }
        }

        return AuthFormValidationResult.success();
    }
}
