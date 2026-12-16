package vn.phuc.pscore.auth;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Reads only text-input components from a Cumulus custom-form response. */
public final class CumulusFormResponseExtractor {

    public List<String> extract(Object result, int expectedFields)
            throws ReflectiveOperationException {
        if (result == null || expectedFields < 1) {
            throw new IllegalArgumentException("Invalid form response.");
        }
        Object response = unwrapResponse(result);
        if (response == null) {
            throw new IllegalArgumentException("Form response is empty.");
        }

        List<String> values = new ArrayList<>(expectedFields);
        try {
            // Cumulus supports a response cursor. Reset before reading so a label
            // element or another consumer cannot leave the cursor at the wrong index.
            CumulusReflection.invoke(response, "reset");
            for (int index = 0; index < expectedFields; index++) {
                Object value = CumulusReflection.invoke(response, "asInput");
                values.add(toText(value, index));
            }
            return List.copyOf(values);
        } catch (NoSuchMethodException oldApi) {
            // Compatibility for older Cumulus builds that expose only asInput(int).
            values.clear();
            for (int index = 0; index < expectedFields; index++) {
                Object value = CumulusReflection.invoke(response, "asInput", index);
                values.add(toText(value, index));
            }
            return List.copyOf(values);
        }
    }

    private String toText(Object value, int index) {
        if (value == null) {
            return "";
        }
        if (value instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException("Invalid text input at index " + index);
    }

    private Object unwrapResponse(Object result) throws ReflectiveOperationException {
        Method responseMethod = findNoArgMethod(result.getClass(), "response");
        return responseMethod == null ? result : responseMethod.invoke(result);
    }

    private Method findNoArgMethod(Class<?> type, String name) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == 0) {
                return method;
            }
        }
        return null;
    }
}
