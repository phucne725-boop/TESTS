
package vn.phuc.pscore.auth;

import java.util.HashSet;
import java.util.Set;

public final class AuthFormValidator {

    public AuthFormValidationResult validate(
            AuthFormDefinition definition
    ) {
        if (definition == null) {
            return AuthFormValidationResult.failure(
                    "Biểu mẫu không hợp lệ."
            );
        }

        if (definition.title().isBlank()
                || definition.submitLabel().isBlank()) {
            return AuthFormValidationResult.failure(
                    "Thiếu tiêu đề hoặc nút xác nhận."
            );
        }

        if (definition.fields().isEmpty()
                || definition.fields().size()
                > AuthFormFieldRules.MAX_FIELDS) {
            return AuthFormValidationResult.failure(
                    "Số lượng trường nhập không hợp lệ."
            );
        }

        Set<String> ids = new HashSet<>();

        for (AuthFormField field : definition.fields()) {
            if (field == null) {
                return AuthFormValidationResult.failure(
                        "Biểu mẫu chứa trường trống."
                );
            }

            if (!AuthFormFieldRules.isValidFieldId(field.id())) {
                return AuthFormValidationResult.failure(
                        "Mã trường nhập không hợp lệ."
                );
            }

            if (!ids.add(field.id())) {
                return AuthFormValidationResult.failure(
                        "Mã trường nhập bị trùng."
                );
            }

            if (field.label().isBlank()
                    || !AuthFormFieldRules.isValidLength(
                            field.label(),
                            AuthFormFieldRules.MAX_LABEL_LENGTH
                    )) {
                return AuthFormValidationResult.failure(
                        "Tên trường nhập không hợp lệ."
                );
            }

            if (field.maxLength() < 1
                    || field.maxLength()
                    > AuthFormFieldRules.MAX_FIELD_LENGTH) {
                return AuthFormValidationResult.failure(
                        "Giới hạn ký tự không hợp lệ."
                );
            }
        }

        return AuthFormValidationResult.success();
    }
}
