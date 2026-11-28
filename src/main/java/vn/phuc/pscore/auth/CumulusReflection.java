
package vn.phuc.pscore.auth;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

public final class CumulusReflection {

    private CumulusReflection() {
    }

    public static Object invoke(
            Object target,
            String methodName,
            Object... arguments
    ) throws ReflectiveOperationException {
        if (target == null) {
            throw new IllegalArgumentException("Target is null.");
        }

        Method method = Arrays.stream(target.getClass().getMethods())
                .filter(candidate ->
                        candidate.getName().equals(methodName))
                .filter(candidate ->
                        candidate.getParameterCount() == arguments.length)
                .filter(candidate ->
                        compatible(candidate.getParameterTypes(), arguments))
                .findFirst()
                .orElseThrow(() -> new NoSuchMethodException(
                        methodName
                ));

        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();

            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }

            throw exception;
        }
    }

    public static Object invokeStatic(
            Class<?> type,
            String methodName,
            Object... arguments
    ) throws ReflectiveOperationException {
        Method method = Arrays.stream(type.getMethods())
                .filter(candidate ->
                        candidate.getName().equals(methodName))
                .filter(candidate ->
                        java.lang.reflect.Modifier.isStatic(
                                candidate.getModifiers()))
                .filter(candidate ->
                        candidate.getParameterCount() == arguments.length)
                .filter(candidate ->
                        compatible(candidate.getParameterTypes(), arguments))
                .findFirst()
                .orElseThrow(() -> new NoSuchMethodException(
                        methodName
                ));

        try {
            return method.invoke(null, arguments);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();

            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }

            throw exception;
        }
    }

    private static boolean compatible(
            Class<?>[] parameterTypes,
            Object[] arguments
    ) {
        for (int i = 0; i < parameterTypes.length; i++) {
            Object argument = arguments[i];

            if (argument == null) {
                if (parameterTypes[i].isPrimitive()) {
                    return false;
                }
                continue;
            }

            Class<?> expected = wrap(parameterTypes[i]);

            if (!expected.isAssignableFrom(argument.getClass())) {
                return false;
            }
        }

        return true;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }

        if (type == boolean.class) return Boolean.class;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        if (type == short.class) return Short.class;
        if (type == byte.class) return Byte.class;
        if (type == char.class) return Character.class;

        return type;
    }
}
