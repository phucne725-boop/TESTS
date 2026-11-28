package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Arrays;

public final class CumulusApiProbe {

    private static final String CUSTOM_FORM =
            "org.geysermc.cumulus.form.CustomForm";

    private ClassLoader getCumulusClassLoader() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("floodgate");

        if (plugin != null && plugin.isEnabled()) {
            return plugin.getClass().getClassLoader();
        }

        return getClass().getClassLoader();
    }

    public boolean isAvailable() {
        try {
            Class.forName(
                    CUSTOM_FORM,
                    false,
                    getCumulusClassLoader()
            );
            return true;

        } catch (ClassNotFoundException | LinkageError exception) {
            return false;
        }
    }

    public boolean hasCustomFormBuilder() {
        if (!isAvailable()) {
            return false;
        }

        try {
            Class<?> formClass = Class.forName(
                    CUSTOM_FORM,
                    false,
                    getCumulusClassLoader()
            );

            Method builderMethod = formClass.getMethod("builder");
            Object builder = builderMethod.invoke(null);

            if (builder == null) {
                return false;
            }

            return Arrays.stream(builder.getClass().getMethods())
                    .anyMatch(method -> method.getName().equals("input"));

        } catch (ReflectiveOperationException | LinkageError exception) {
            return false;
        }
    }
        }
