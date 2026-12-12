package org.kkaemok.skkaemok.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Sets TAB's custom tab-list name through its API, which TAB then formats and sends.
 *
 * <p>Only names Skkaemok set are cleared: a reset leaves a value another plugin set in the
 * meantime. TAB forgets API values when it reloads or loads a player again, so its load events
 * ask for the names to be applied again. When TAB does not take a name, because the call fails
 * or TAB has not loaded the player, the player counts as not formatted by TAB until a later call
 * succeeds, so Skkaemok sends that player's tab-list name itself in the meantime.
 */
public final class TabCustomNameBridge {
    private static final String API = "me.neznamy.tab.api.";

    private final JavaPlugin plugin;
    private final TabIntegration tabIntegration;
    private final Object lock = new Object();
    /** The custom name Skkaemok last gave TAB, per player. */
    private final Map<UUID, String> owned = new ConcurrentHashMap<>();
    /** Players whose last custom name TAB did not take. */
    private final Set<UUID> rejected = ConcurrentHashMap.newKeySet();

    private boolean initialized;
    private boolean available;
    private volatile boolean closed;
    private boolean warnedApi;
    private boolean warnedFormatting;
    /** The handlers registered with TAB's event bus, and how to remove them. */
    private Registration registration;

    private Method getInstance;
    private Method getPlayerByUuid;
    private Method getTabListFormatManager;
    private Method getEventBus;
    private Method tabPlayerId;
    private Method eventPlayer;
    private Method setName;
    private Method getCustomName;
    private Class<?> handlerType;
    private Class<?> tabLoadEvent;
    private Class<?> playerLoadEvent;

    private record Registration(Object bus, List<Object> handlers, Method unregister) {}

    public TabCustomNameBridge(JavaPlugin plugin, TabIntegration tabIntegration) {
        if (plugin == null || tabIntegration == null) {
            throw new IllegalArgumentException("Plugin and TabIntegration cannot be null");
        }
        this.plugin = plugin;
        this.tabIntegration = tabIntegration;
    }

    /**
     * Gives TAB the player's custom name. Returns true when TAB accepted it; false when TAB
     * integration is off, TAB's tab-list formatting is disabled, the player is not loaded in TAB
     * yet or the call failed. Until a later call succeeds, {@link #formatsTabList} is false.
     */
    public boolean setCustomTabName(Player player, String customName) {
        if (player == null || customName == null || customName.isBlank()) {
            return false;
        }
        UUID id = player.getUniqueId();
        if (closed || !tabIntegration.shouldUseTabCustomTabName()) {
            // Integration was switched off: give back what Skkaemok set before.
            resetCustomTabName(player);
            return false;
        }
        Target target = target(id);
        if (target == null) {
            rejected.add(id);
            return false;
        }
        try {
            if (setName.invoke(target.manager(), target.tabPlayer(), customName) instanceof Boolean accepted
                    && !accepted) {
                rejected.add(id);
                return false;
            }
            owned.put(id, customName);
            rejected.remove(id);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            rejected.add(id);
            warnApi("Failed to set the TAB custom tab name: " + cause(ex));
            return false;
        }
    }

    /** Clears the player's custom name in TAB, if it is still the one Skkaemok set. */
    public void resetCustomTabName(Player player) {
        if (player == null) {
            return;
        }
        rejected.remove(player.getUniqueId());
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
            warnApi("Failed to reset the TAB custom tab name: " + cause(ex));
        }
    }

    /**
     * True when TAB formats this player's tab-list name, so Skkaemok should not send one: TAB
     * integration is on, TAB's formatting is enabled, TAB has loaded the player and took the
     * last custom name Skkaemok gave it.
     */
    public boolean formatsTabList(Player player) {
        return player != null
                && !closed
                && tabIntegration.shouldUseTabCustomTabName()
                && !rejected.contains(player.getUniqueId())
                && target(player.getUniqueId()) != null;
    }

    /**
     * Calls {@code reload} after TAB reloads and {@code playerLoaded} after TAB loads a player,
     * both on the server thread. TAB discards API values at those points. Registers once; if
     * TAB refuses one of the two handlers, neither stays registered.
     */
    public void onTabLoad(Runnable reload, Consumer<UUID> playerLoaded) {
        synchronized (lock) {
            if (closed || registration != null || !ensureInitialized() || getEventBus == null) {
                return;
            }
        }
        List<Object> registered = new ArrayList<>();
        Object bus = null;
        Method unregister = null;
        try {
            Object api = getInstance.invoke(null);
            bus = api == null ? null : getEventBus.invoke(api);
            if (bus == null) return;
            Class<?> busType = Class.forName(API + "event.EventBus", true, getInstance.getDeclaringClass().getClassLoader());
            Method register = busType.getMethod("register", Class.class, handlerType);
            unregister = busType.getMethod("unregister", handlerType);
            Object loadHandler = handler(event -> onServerThread(() -> {
                owned.clear();
                rejected.clear();
                reload.run();
            }));
            Object playerHandler = handler(event -> {
                UUID id = loadedPlayer(event);
                if (id != null) onServerThread(() -> {
                    owned.remove(id);
                    rejected.remove(id);
                    playerLoaded.accept(id);
                });
            });
            register.invoke(bus, tabLoadEvent, loadHandler);
            registered.add(loadHandler);
            register.invoke(bus, playerLoadEvent, playerHandler);
            registered.add(playerHandler);
            synchronized (lock) {
                if (!closed) {
                    registration = new Registration(bus, List.copyOf(registered), unregister);
                    return;
                }
            }
            unregisterAll(bus, registered, unregister);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            if (bus != null && unregister != null) unregisterAll(bus, registered, unregister);
            warnApi("Could not listen for TAB reloads; custom tab names return on the next update: " + cause(ex));
        }
    }

    /** Clears every custom name Skkaemok set and stops listening to TAB. Safe to call twice. */
    public void close() {
        Registration current;
        synchronized (lock) {
            if (closed) return;
            current = registration;
            registration = null;
        }
        for (UUID id : Map.copyOf(owned).keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) resetCustomTabName(player);
        }
        owned.clear();
        rejected.clear();
        closed = true;
        if (current != null) unregisterAll(current.bus(), current.handlers(), current.unregister());
    }

    /** True while handlers are registered with TAB's event bus. */
    boolean listening() {
        synchronized (lock) {
            return registration != null;
        }
    }

    private void unregisterAll(Object bus, List<Object> handlers, Method unregister) {
        for (Object handler : handlers) {
            try {
                // TAB keeps typed handlers apart from listener objects: only the typed overload
                // removes a handler registered with register(Class, EventHandler).
                unregister.invoke(bus, handler);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                plugin.getLogger().warning("Could not unregister a TAB event handler: " + cause(ex)
                        + ". It stays inactive until TAB reloads.");
            }
        }
    }

    private Object handler(Consumer<Object> action) {
        return Proxy.newProxyInstance(handlerType.getClassLoader(), new Class<?>[] {handlerType}, (proxy, method, args) -> {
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
            Object tabPlayer = eventPlayer.invoke(event);
            return tabPlayer == null ? null : (UUID) tabPlayerId.invoke(tabPlayer);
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
            return new Target(manager, tabPlayer);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            warnApi("Failed to reach the TAB API: " + cause(ex));
            return null;
        }
    }

    /**
     * Resolves TAB's API once, from its interfaces rather than the classes behind them, so the
     * calls do not depend on how TAB implements them.
     */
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
                Class<?> tabApi = Class.forName(API + "TabAPI", true, classLoader);
                ClassLoader tab = tabApi.getClassLoader();
                Class<?> tabPlayer = Class.forName(API + "TabPlayer", true, tab);
                Class<?> formatManager = Class.forName(API + "tablist.TabListFormatManager", true, tab);
                getInstance = tabApi.getMethod("getInstance");
                getPlayerByUuid = tabApi.getMethod("getPlayer", UUID.class);
                getTabListFormatManager = tabApi.getMethod("getTabListFormatManager");
                tabPlayerId = tabPlayer.getMethod("getUniqueId");
                setName = formatManager.getMethod("setName", tabPlayer, String.class);
                try {
                    getCustomName = formatManager.getMethod("getCustomName", tabPlayer);
                } catch (NoSuchMethodException ignored) {
                    getCustomName = null; // Without it, a reset clears whatever name TAB holds.
                }
                try {
                    getEventBus = tabApi.getMethod("getEventBus");
                    handlerType = Class.forName(API + "event.EventHandler", true, tab);
                    tabLoadEvent = Class.forName(API + "event.plugin.TabLoadEvent", true, tab);
                    playerLoadEvent = Class.forName(API + "event.player.PlayerLoadEvent", true, tab);
                    eventPlayer = playerLoadEvent.getMethod("getPlayer");
                } catch (ReflectiveOperationException | LinkageError ex) {
                    getEventBus = null; // An older TAB without events: names return on the next update.
                }
                available = true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                available = false;
                warnApi("TAB API not available for custom tab names: " + e);
            }
            return available;
        }
    }

    private static String cause(Throwable ex) {
        Throwable cause = ex instanceof InvocationTargetException invocation && invocation.getCause() != null
                ? invocation.getCause()
                : ex;
        return cause.toString();
    }

    private void warnApi(String message) {
        synchronized (lock) {
            if (warnedApi) return;
            warnedApi = true;
        }
        plugin.getLogger().warning(message + " Skkaemok sends tab-list names itself while TAB does not take them.");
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
