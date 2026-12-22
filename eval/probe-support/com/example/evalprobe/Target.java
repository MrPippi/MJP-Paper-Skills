package com.example.evalprobe;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * The generated plugin under test. Probes reach it only through its plugin name and the public methods the
 * task's prompt asks for, called by reflection, so they work with whatever classes the agent wrote.
 */
public final class Target {

    public static final String NAME = "EvalPlugin";

    private Target() {
    }

    /** The generated plugin, or null when it did not load. */
    public static Plugin plugin() {
        return Bukkit.getPluginManager().getPlugin(NAME);
    }

    /** Calls a public method of the main class; the first method with that name and argument count wins. */
    public static Object call(String method, Object... args) throws Exception {
        Plugin plugin = plugin();
        if (plugin == null) {
            throw new IllegalStateException(NAME + " is not loaded");
        }
        Method found = Arrays.stream(plugin.getClass().getMethods())
                .filter(m -> m.getName().equals(method) && m.getParameterCount() == args.length)
                .findFirst()
                .orElseThrow(() -> new NoSuchMethodException(plugin.getClass().getName() + "#" + method + " with " + args.length + " argument(s)"));
        try {
            return found.invoke(plugin, args);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }
}
