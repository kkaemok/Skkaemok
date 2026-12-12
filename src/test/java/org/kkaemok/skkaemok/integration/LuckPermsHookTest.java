package org.kkaemok.skkaemok.integration;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedDataManager;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.event.EventBus;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.node.NodeMutateEvent;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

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

    private static net.luckperms.api.node.Node node(net.luckperms.api.node.NodeType<?> type, String key) {
        net.luckperms.api.node.Node node = mock(net.luckperms.api.node.Node.class);
        doReturn(type).when(node).getType();
        when(node.getKey()).thenReturn(key);
        return node;
    }

    /** A group edit is reported only when it can change a prefix or suffix. */
    @Test
    void groupEditsThatDecideAPrefixOrSuffixAreDisplayChanges() {
        var prefix = node(net.luckperms.api.node.NodeType.PREFIX, "prefix.100.[Nether] ");
        var suffix = node(net.luckperms.api.node.NodeType.SUFFIX, "suffix.10.!");
        var parent = node(net.luckperms.api.node.NodeType.INHERITANCE, "group.vip");
        var weight = node(net.luckperms.api.node.NodeType.WEIGHT, "weight.10");
        var meta = node(net.luckperms.api.node.NodeType.META, "meta.color.red");
        var permission = node(net.luckperms.api.node.NodeType.PERMISSION, "essentials.fly");

        assertTrue(LuckPermsHook.changesDisplay(Set.of(prefix), Set.of()), "removing the last prefix");
        assertTrue(LuckPermsHook.changesDisplay(Set.of(), Set.of(prefix)));
        assertTrue(LuckPermsHook.changesDisplay(Set.of(permission), Set.of(permission, suffix)));
        assertTrue(LuckPermsHook.changesDisplay(Set.of(), Set.of(parent)));
        assertTrue(LuckPermsHook.changesDisplay(Set.of(weight), Set.of()));
        assertTrue(LuckPermsHook.changesDisplay(Set.of(), Set.of(meta)));
        assertFalse(LuckPermsHook.changesDisplay(Set.of(prefix), Set.of(prefix, permission)), "a permission only");
        assertFalse(LuckPermsHook.changesDisplay(Set.of(prefix, permission), Set.of(prefix)));
        assertFalse(LuckPermsHook.changesDisplay(Set.of(), Set.of()));
    }

    /**
     * LuckPerms clears its members' cached data only once a group edit is saved, which with a
     * remote database can be after the next tick. The refresh must not read the old prefix.
     */
    @Test
    void aGroupEditIsReadFreshWhileItsSaveIsStillPending() {
        UUID id = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        String[] stored = {"[Old] "};
        String[] cached = {"[Old] "};
        CachedDataManager data = mock(CachedDataManager.class);
        CachedMetaData meta = mock(CachedMetaData.class);
        when(data.getMetaData()).thenReturn(meta);
        when(meta.getPrefix()).thenAnswer(invocation -> cached[0]);
        doAnswer(invocation -> cached[0] = stored[0]).when(data).invalidate();
        User user = mock(User.class);
        when(user.getCachedData()).thenReturn(data);
        UserManager users = mock(UserManager.class);
        when(users.getUser(id)).thenReturn(user);
        Map<Class<?>, Consumer<Object>> handlers = new HashMap<>();
        EventBus bus = mock(EventBus.class);
        when(bus.subscribe(any(), any(Class.class), any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked") Consumer<Object> handler = invocation.getArgument(2);
            handlers.put(invocation.getArgument(1), handler);
            return mock(EventSubscription.class);
        });
        LuckPerms api = mock(LuckPerms.class);
        when(api.getUserManager()).thenReturn(users);
        when(api.getEventBus()).thenReturn(bus);
        List<Runnable> tasks = new ArrayList<>();
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTask(any(Plugin.class), any(Runnable.class))).thenAnswer(invocation -> {
            tasks.add(invocation.getArgument(1));
            return null;
        });
        PluginManager plugins = mock(PluginManager.class);
        when(plugins.isPluginEnabled("LuckPerms")).thenReturn(true);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.isEnabled()).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<LuckPermsProvider> provider = mockStatic(LuckPermsProvider.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(invocation -> List.of(player));
            provider.when(LuckPermsProvider::get).thenReturn(api);
            LuckPermsHook hook = new LuckPermsHook(plugin);
            List<String> shown = new ArrayList<>();
            hook.registerMetaListener(uuid -> shown.add(hook.getPrefix(uuid)));
            assertEquals("[Old] ", hook.getPrefix(id));

            // /lp group default meta addprefix: the group holds the node, the save is pending.
            stored[0] = "[New] ";
            var prefix = node(net.luckperms.api.node.NodeType.PREFIX, "prefix.100.[New] ");
            NodeMutateEvent edit = mock(NodeMutateEvent.class);
            when(edit.isGroup()).thenReturn(true);
            when(edit.getDataBefore()).thenReturn(Set.of());
            when(edit.getDataAfter()).thenReturn(Set.of(prefix));
            handlers.get(NodeMutateEvent.class).accept(edit);
            assertEquals(1, tasks.size());
            tasks.removeFirst().run();

            assertEquals(List.of("[New] "), shown);
        }
    }

    /**
     * Without LuckPerms installed, creating the hook must not load any LuckPerms class: the
     * hook, and the listener the plugin registers, load with those classes hidden.
     */
    @Test
    void theHookLoadsWhenLuckPermsIsNotInstalled() throws Exception {
        java.net.URL[] urls = Arrays.stream(System.getProperty("java.class.path").split(java.io.File.pathSeparator))
                .filter(entry -> !entry.toLowerCase(java.util.Locale.ROOT).contains("luckperms"))
                .map(entry -> {
                    try {
                        return java.nio.file.Path.of(entry).toUri().toURL();
                    } catch (java.net.MalformedURLException ex) {
                        throw new IllegalStateException(ex);
                    }
                })
                .toArray(java.net.URL[]::new);
        try (java.net.URLClassLoader loader = new java.net.URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("net.luckperms.api.node.NodeType"));
            Class<?> hook = Class.forName(LuckPermsHook.class.getName(), true, loader);
            assertNotSame(LuckPermsHook.class, hook);
            for (Class<?> nested : hook.getDeclaredClasses()) {
                if (Listener.class.getName().equals(nested.getInterfaces().length > 0 ? nested.getInterfaces()[0].getName() : "")) {
                    Class.forName(nested.getName(), true, loader);
                }
            }
        }
    }
}
