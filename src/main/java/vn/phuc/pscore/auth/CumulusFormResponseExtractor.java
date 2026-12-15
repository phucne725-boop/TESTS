package vn.phuc.pscore.auth;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Reads Bedrock custom-form inputs by their declared index. */
public final class CumulusFormResponseExtractor {

    public List<String> extract(
            Object result,
            int expectedFields
    ) throws ReflectiveOperationException {
        if (result == null || expectedFields < 1) {
            throw new IllegalArgumentException("Invalid form response.");
        }

        Object response = unwrapResponse(result);
        if (response == null) {
            throw new IllegalArgumentException("Form response is empty.");
        }

        List<String> values = new ArrayList<>(expectedFields);
        for (int index = 0; index < expectedFields; index++) {
            Object value = CumulusReflection.invoke(
                    response,
                    "asInput",
                    index
            );

            if (value == null) {
                // Keep the input position. Validation below decides whether
                // an empty value is allowed for the corresponding field.
                values.add("");
            } else if (value instanceof String text) {
                values.add(text);
            } else {
                throw new IllegalArgumentException(
                        "Invalid text input at index " + index
                );
            }
        }

        return List.copyOf(values);
    }

    private Object unwrapResponse(Object result)
            throws ReflectiveOperationException {
        Method responseMethod = findNoArgMethod(
                result.getClass(),
                "response"
        );

        return responseMethod == null
                ? result
                : responseMethod.invoke(result);
    }

    private Method findNoArgMethod(Class<?> type, String name) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == 0) {
                return method;
            }
        }
        return null;
    }
}
