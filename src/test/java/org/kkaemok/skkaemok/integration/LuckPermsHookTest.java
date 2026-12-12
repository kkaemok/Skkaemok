package org.kkaemok.skkaemok.integration;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LuckPermsHookTest {
    /**
     * Bukkit resolves every method signature of a listener when it registers one. Without
     * LuckPerms installed, a LuckPerms type in any of them makes registration fail.
     */
    @Test
    void theWorldChangeListenerNamesNoLuckPermsType() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("integration.luckperms.enabled", false);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(config);
        Listener listener = new LuckPermsHook(plugin).worldChangeListener();

        List<Class<?>> types = new ArrayList<>();
        List<Method> methods = new ArrayList<>(Arrays.asList(listener.getClass().getDeclaredMethods()));
        methods.addAll(Arrays.asList(listener.getClass().getMethods()));
        for (Method method : methods) {
            types.add(method.getReturnType());
            types.addAll(Arrays.asList(method.getParameterTypes()));
        }
        assertTrue(types.stream().noneMatch(type -> type.getName().startsWith("net.luckperms")), types.toString());
        assertTrue(methods.stream().anyMatch(method -> method.isAnnotationPresent(EventHandler.class)));
    }
}
