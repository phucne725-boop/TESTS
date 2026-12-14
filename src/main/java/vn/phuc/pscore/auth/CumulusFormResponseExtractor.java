package vn.phuc.pscore.auth;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public final class CumulusFormResponseExtractor {

    public List<String> extract(
            Object result,
            int expectedFields
    ) throws ReflectiveOperationException {
        if (result == null || expectedFields < 1) {
            throw new IllegalArgumentException(
                    "Invalid form response."
            );
        }

        Object response = result;

        Method responseMethod = findNoArgMethod(
                result.getClass(),
                "response"
        );

        if (responseMethod != null) {
            response = responseMethod.invoke(result);
        }

        if (response == null) {
            throw new IllegalArgumentException(
                    "Form response is empty."
            );
        }

        List<String> values = new ArrayList<>();

        for (int i = 0; i < expectedFields; i++) {
            Object value = CumulusReflection.invoke(
                    response,
                    "asInput"
            );

            if (value == null) {
                // Cumulus may return null for an empty optional-style input.
                // Preserve the field position; the submission factory will
                // reject it as an empty required password without skipping it.
                values.add("");
            } else if (value instanceof String text) {
                values.add(text);
            } else {
                throw new IllegalArgumentException(
                        "Invalid text input at index " + i
                );
            }
        }

        return List.copyOf(values);
    }

    private Method findNoArgMethod(
            Class<?> type,
            String name
    ) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == 0) {
                return method;
            }
        }

        return null;
    }
}
