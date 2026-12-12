package org.kkaemok.skkaemok.integration;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.event.context.ContextUpdateEvent;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.node.NodeMutateEvent;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.NodeType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Reads LuckPerms prefixes and suffixes for the player's current contexts, and reports players
 * whose metadata may have changed: after a recalculation, a context update, a change to a
 * group's prefixes, suffixes, meta, parents or weight, or a world change, which LuckPerms does
 * not always report. Reports for one player within a tick are merged.
 */
public final class LuckPermsHook {
    private final JavaPlugin plugin;
    private LuckPerms luckPerms;
    private boolean enabled;
    private EventSubscription<UserDataRecalculateEvent> subscription;
    private EventSubscription<ContextUpdateEvent> contextSubscription;
    private EventSubscription<NodeMutateEvent> groupSubscription;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean everyonePending = new AtomicBoolean();
    private Consumer<UUID> onUpdate;

    public LuckPermsHook(JavaPlugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("Plugin cannot be null");
        }
        this.plugin = plugin;
        reload();
    }

    public String getPrefix(UUID playerId) {
        LuckPerms api = luckPerms;
        if (!enabled || api == null || playerId == null) {
            return "";
        }
        User user = api.getUserManager().getUser(playerId);
        if (user == null) {
            return "";
        }
        CachedMetaData meta = user.getCachedData().getMetaData();
        String prefix = meta.getPrefix();
        return prefix == null ? "" : prefix;
    }

    public String getSuffix(UUID playerId) {
        LuckPerms api = luckPerms;
        if (!enabled || api == null || playerId == null) {
            return "";
        }
        User user = api.getUserManager().getUser(playerId);
        if (user == null) {
            return "";
        }
        CachedMetaData meta = user.getCachedData().getMetaData();
        String suffix = meta.getSuffix();
        return suffix == null ? "" : suffix;
    }

    public String getPrimaryGroup(UUID playerId) {
        LuckPerms api = luckPerms;
        if (!enabled || api == null || playerId == null) {
            return "";
        }
        User user = api.getUserManager().getUser(playerId);
        if (user == null) {
            return "";
        }
        String group = user.getPrimaryGroup();
        return group == null ? "" : group;
    }

    public int getPrimaryGroupWeight(UUID playerId) {
        LuckPerms api = luckPerms;
        if (!enabled || api == null || playerId == null) {
            return 0;
        }

        String primaryGroup = getPrimaryGroup(playerId);
        if (primaryGroup.isEmpty()) {
            return 0;
        }

        Group group = api.getGroupManager().getGroup(primaryGroup);
        if (group == null) {
            return 0;
        }
        return group.getWeight().orElse(0);
    }

    public synchronized void reload() {
        closeSubscription();

        boolean configEnabled = plugin.getConfig().getBoolean("integration.luckperms.enabled", true);
        if (!configEnabled) {
            this.luckPerms = null;
            this.enabled = false;
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            this.luckPerms = null;
            this.enabled = false;
            plugin.getLogger().info("LuckPerms not found. Prefix/suffix integration disabled.");
            return;
        }

        LuckPerms api;
        try {
            api = LuckPermsProvider.get();
        } catch (IllegalStateException e) {
            api = null;
        } catch (LinkageError e) {
            api = null;
        }

        this.luckPerms = api;
        this.enabled = api != null;
        if (!enabled) {
            plugin.getLogger().info("LuckPerms not found. Prefix/suffix integration disabled.");
            return;
        }

        if (onUpdate != null) {
            subscribe(onUpdate);
        }
    }

    public synchronized void registerMetaListener(Consumer<UUID> onUpdate) {
        this.onUpdate = onUpdate;
        closeSubscription();

        if (!enabled || onUpdate == null) {
            return;
        }
        subscribe(onUpdate);
    }

    private void subscribe(Consumer<UUID> onUpdate) {
        LuckPerms api = this.luckPerms;
        if (api == null) {
            return;
        }

        subscription = api.getEventBus().subscribe(plugin, UserDataRecalculateEvent.class,
                event -> changed(event.getUser().getUniqueId()));
        contextSubscription = api.getEventBus().subscribe(plugin, ContextUpdateEvent.class,
                event -> event.getSubject(Player.class).ifPresent(player -> changed(player.getUniqueId())));
        // Editing a group, such as /lp group default meta removeprefix, invalidates its members'
        // data, but they are recalculated, and reported, only when something next reads it.
        groupSubscription = api.getEventBus().subscribe(plugin, NodeMutateEvent.class, event -> {
            if (event.isGroup() && changesDisplay(event.getDataBefore(), event.getDataAfter())) everyoneChanged();
        });
    }

    /** Whether nodes that decide a prefix or suffix were added or removed. */
    static boolean changesDisplay(Set<Node> before, Set<Node> after) {
        return GroupEdits.changesDisplay(before, after);
    }

    /**
     * Holds the LuckPerms node types. A static field of this class would load them as soon as
     * the hook is created, which fails when LuckPerms is not installed.
     */
    private static final class GroupEdits {
        private static final Set<NodeType<?>> DISPLAY_NODES =
                Set.of(NodeType.PREFIX, NodeType.SUFFIX, NodeType.META, NodeType.INHERITANCE, NodeType.WEIGHT);

        static boolean changesDisplay(Set<Node> before, Set<Node> after) {
            Set<Node> changed = new HashSet<>(before);
            changed.addAll(after);
            Set<Node> unchanged = new HashSet<>(before);
            unchanged.retainAll(after);
            changed.removeAll(unchanged);
            for (Node node : changed) if (DISPLAY_NODES.contains(node.getType())) return true;
            return false;
        }
    }

    /**
     * Reports every online player once on the next tick. Members are not known before then.
     * LuckPerms clears its members' cached data only after the group is saved, which with a
     * remote database can be later, so each player's cached data is cleared here first and
     * read again from the edited group.
     */
    private void everyoneChanged() {
        Consumer<UUID> listener = onUpdate;
        if (listener == null || !plugin.isEnabled() || !everyonePending.compareAndSet(false, true)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            everyonePending.set(false);
            LuckPerms api = luckPerms;
            if (!enabled || api == null) return;
            for (Player player : Bukkit.getOnlinePlayers()) {
                User user = api.getUserManager().getUser(player.getUniqueId());
                if (user != null) user.getCachedData().invalidate();
                listener.accept(player.getUniqueId());
            }
        });
    }

    /**
     * World-specific prefixes change with the world, and LuckPerms may not post an event. The
     * listener is a separate class because Bukkit reads every method signature of a listener,
     * and this class names LuckPerms types that are missing when LuckPerms is not installed.
     */
    public Listener worldChangeListener() {
        return new WorldChangeListener(this);
    }

    private record WorldChangeListener(LuckPermsHook hook) implements Listener {
        @EventHandler(priority = EventPriority.MONITOR)
        public void onWorldChange(PlayerChangedWorldEvent event) {
            if (hook.enabled) hook.changed(event.getPlayer().getUniqueId());
        }
    }

    /** Runs the update listener once on the next tick, however often the player is reported. */
    private void changed(UUID uuid) {
        Consumer<UUID> listener = onUpdate;
        if (listener == null || !plugin.isEnabled() || !pending.add(uuid)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            pending.remove(uuid);
            if (enabled) listener.accept(uuid);
        });
    }

    private void closeSubscription() {
        if (subscription != null) {
            subscription.close();
            subscription = null;
        }
        if (contextSubscription != null) {
            contextSubscription.close();
            contextSubscription = null;
        }
        if (groupSubscription != null) {
            groupSubscription.close();
            groupSubscription = null;
        }
    }

    public synchronized void close() {
        closeSubscription();
    }
}
