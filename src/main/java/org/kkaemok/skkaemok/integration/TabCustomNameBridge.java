package org.kkaemok.skkaemok.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Sets TAB's custom tab-list name through its API, which TAB then formats and sends.
 *
 * <p>Only names Skkaemok set are cleared: a reset leaves a value another plugin set in the
 * meantime. TAB forgets API values when it reloads or loads a player again, so its load events
 * ask for the names to be applied again.
 */
public final class TabCustomNameBridge {
    private final JavaPlugin plugin;
    private final TabIntegration tabIntegration;
    private final Object lock = new Object();
    /** The custom name Skkaemok last gave TAB, per player. */
    private final Map<UUID, String> owned = new ConcurrentHashMap<>();

    private boolean initialized;
    private boolean available;
    private volatile boolean closed;
    private boolean warnedApi;
    private boolean warnedFormatting;
    private Object eventBus;
    private Object loadHandler;
    private Object playerHandler;

    private Method getInstance;
    private Method getPlayerByUuid;
    private Method getTabListFormatManager;
    private Method tabPlayerId;
    private Method setName;
    private Method getCustomName;

    public TabCustomNameBridge(JavaPlugin plugin, TabIntegration tabIntegration) {
        if (plugin == null || tabIntegration == null) {
            throw new IllegalArgumentException("Plugin and TabIntegration cannot be null");
        }
        this.plugin = plugin;
        this.tabIntegration = tabIntegration;
    }

    /**
     * Gives TAB the player's custom name. Returns true when TAB accepted it; false when TAB
     * integration is off, TAB's tab-list formatting is disabled or the player is not loaded yet.
     */
    public boolean setCustomTabName(Player player, String customName) {
        if (player == null || customName == null || customName.isBlank()) {
            return false;
        }
        if (!tabIntegration.shouldUseTabCustomTabName()) {
            // Integration was switched off: give back what Skkaemok set before.
            resetCustomTabName(player);
            return false;
        }
        Target target = target(player.getUniqueId());
        if (target == null) {
            return false;
        }
        try {
            setName.invoke(target.manager(), target.tabPlayer(), customName);
            owned.put(player.getUniqueId(), customName);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            warnApi("Failed to set the TAB custom tab name: " + ex);
            return false;
        }
    }

    /** Clears the player's custom name in TAB, if it is still the one Skkaemok set. */
    public void resetCustomTabName(Player player) {
        if (player == null) {
            return;
        }
        String previous = owned.remove(player.getUniqueId());
        if (previous == null) {
            return;
        }
        Target target = target(player.getUniqueId());
        if (target == null) {
            return;
        }
        try {
            if (getCustomName != null
                    && !Objects.equals(previous, getCustomName.invoke(target.manager(), target.tabPlayer()))) {
                return;
            }
            setName.invoke(target.manager(), target.tabPlayer(), (Object) null);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            warnApi("Failed to reset the TAB custom tab name: " + ex);
        }
    }

    /** True when TAB formats this player's tab-list name, so Skkaemok should not send one. */
    public boolean formatsTabList(Player player) {
        return player != null
                && tabIntegration.shouldUseTabCustomTabName()
                && target(player.getUniqueId()) != null;
    }

    /**
     * Calls {@code reload} after TAB reloads and {@code playerLoaded} after TAB loads a player,
     * both on the server thread. TAB discards API values at those points.
     */
    public void onTabLoad(Runnable reload, Consumer<UUID> playerLoaded) {
        if (!ensureInitialized() || eventBus != null) {
            return;
        }
        try {
            Object api = getInstance.invoke(null);
            Object bus = api == null ? null : api.getClass().getMethod("getEventBus").invoke(api);
            if (bus == null) return;
            ClassLoader loader = getInstance.getDeclaringClass().getClassLoader();
            Class<?> tabLoad = Class.forName("me.neznamy.tab.api.event.plugin.TabLoadEvent", true, loader);
            Class<?> playerLoad = Class.forName("me.neznamy.tab.api.event.player.PlayerLoadEvent", true, loader);
            Method register = null;
            for (Method method : bus.getClass().getMethods())
                if (method.getName().equals("register")
                        && method.getParameterCount() == 2
                        && method.getParameterTypes()[0] == Class.class
                        && method.getParameterTypes()[1].isInterface())
                    register = method;
            if (register == null) return;
            Class<?> handlerType = register.getParameterTypes()[1];
            loadHandler = handler(handlerType, event -> onServerThread(() -> {
                owned.clear();
                reload.run();
            }));
            playerHandler = handler(handlerType, event -> {
                UUID id = loadedPlayer(event);
                if (id != null) onServerThread(() -> {
                    owned.remove(id);
                    playerLoaded.accept(id);
                });
            });
            register.invoke(bus, tabLoad, loadHandler);
            register.invoke(bus, playerLoad, playerHandler);
            eventBus = bus;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            warnApi("Could not listen for TAB reloads; custom tab names return on the next update: " + ex);
        }
    }

    /** Clears every custom name Skkaemok set and stops listening to TAB. */
    public void close() {
        for (UUID id : Map.copyOf(owned).keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) resetCustomTabName(player);
        }
        owned.clear();
        closed = true;
        Object bus = eventBus;
        eventBus = null;
        if (bus == null) return;
        for (Object handler : new Object[] {loadHandler, playerHandler}) {
            try {
                Method unregister = bus.getClass().getMethod("unregister", Object.class);
                unregister.invoke(bus, handler);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Older TAB versions cannot unregister; the handlers check closed.
            }
        }
    }

    private Object handler(Class<?> type, Consumer<Object> action) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "equals" -> { return args != null && args.length == 1 && proxy == args[0]; }
                case "hashCode" -> { return System.identityHashCode(proxy); }
                case "toString" -> { return "Skkaemok TAB listener"; }
                default -> {
                    if (!closed && args != null && args.length == 1) action.accept(args[0]);
                    return null;
                }
            }
        });
    }

    private UUID loadedPlayer(Object event) {
        try {
            Object tabPlayer = event.getClass().getMethod("getPlayer").invoke(event);
            if (tabPlayer == null) return null;
            if (tabPlayerId == null) tabPlayerId = tabPlayer.getClass().getMethod("getUniqueId");
            return (UUID) tabPlayerId.invoke(tabPlayer);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    private void onServerThread(Runnable task) {
        if (closed || !plugin.isEnabled()) return;
        if (Bukkit.isPrimaryThread()) task.run();
        else Bukkit.getScheduler().runTask(plugin, () -> {
            if (!closed) task.run();
        });
    }

    private record Target(Object manager, Object tabPlayer) {}

    /** TAB's tab-list format manager and player, or null when either is unavailable now. */
    private Target target(UUID playerId) {
        if (playerId == null || !ensureInitialized()) {
            return null;
        }
        try {
            Object api = getInstance.invoke(null);
            if (api == null) return null;
            Object manager = getTabListFormatManager.invoke(api);
            if (manager == null) {
                warnFormatting();
                return null;
            }
            Object tabPlayer = getPlayerByUuid.invoke(api, playerId);
            if (tabPlayer == null) return null; // Not loaded yet; PlayerLoadEvent applies it.
            if (!resolveMethods(manager.getClass(), tabPlayer.getClass())) return null;
            return new Target(manager, tabPlayer);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            warnApi("Failed to reach the TAB API: " + ex);
            return null;
        }
    }

    private boolean resolveMethods(Class<?> managerClass, Class<?> tabPlayerClass) {
        synchronized (lock) {
            if (setName != null) return true;
            for (Method method : managerClass.getMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if (method.getName().equals("setName") && types.length == 2
                        && types[0].isAssignableFrom(tabPlayerClass) && types[1] == String.class)
                    setName = method;
                if (method.getName().equals("getCustomName") && types.length == 1
                        && types[0].isAssignableFrom(tabPlayerClass) && method.getReturnType() == String.class)
                    getCustomName = method;
            }
            if (setName == null) warnApi("TAB's TabListFormatManager has no setName(TabPlayer, String).");
            return setName != null;
        }
    }

    private boolean ensureInitialized() {
        synchronized (lock) {
            if (initialized) {
                return available;
            }
            initialized = true;
            if (tabIntegration.isTabMissing()) {
                available = false;
                return false;
            }
            try {
                ClassLoader classLoader = plugin.getClass().getClassLoader();
                Class<?> tabApiClass = Class.forName("me.neznamy.tab.api.TabAPI", true, classLoader);
                getInstance = tabApiClass.getMethod("getInstance");
                getPlayerByUuid = tabApiClass.getMethod("getPlayer", UUID.class);
                getTabListFormatManager = tabApiClass.getMethod("getTabListFormatManager");
                available = true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                available = false;
                warnApi("TAB API not available for custom tab names: " + e);
            }
            return available;
        }
    }

    private void warnApi(String message) {
        synchronized (lock) {
            if (warnedApi) return;
            warnedApi = true;
        }
        plugin.getLogger().warning(message + " Skkaemok sends tab-list names itself.");
    }

    private void warnFormatting() {
        synchronized (lock) {
            if (warnedFormatting) return;
            warnedFormatting = true;
        }
        plugin.getLogger().warning(
                "TAB is installed but its tab-list name formatting is disabled, so TAB cannot show"
                        + " nicknames. Skkaemok sends tab-list names itself. Enable TAB's"
                        + " tablist-name-formatting or set tab.integration to false.");
    }
}
