package org.kkaemok.skkaemok.name;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.chat.NameRewriteService;
import org.kkaemok.skkaemok.display.DisplayFormatter;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Builds snapshots on the server thread, never scans Bukkit players from the network thread.
 *
 * <p>Identities are cached: one global identity per online player, plus a viewer-specific
 * identity only where that viewer holds a nickname or chat-name override for the player. A
 * change re-parses only the affected scope, then rebuilds the indexes that contain it.
 */
public final class NameSnapshots implements Listener, AutoCloseable {
    private static final NameIndex EMPTY = new NameIndex(List.of());
    private record Pair(UUID target, UUID viewer) {}

    private final NameManager names;
    private final ChatNameManager chat;
    private final ViewerNameManager viewers;
    private final NameRewriteService output;
    private final DisplayFormatter formatter;
    private final JavaPlugin plugin;
    private volatile NameIndex global = EMPTY;
    private volatile Map<UUID, NameIndex> snapshots = Map.of();

    // Server-thread state.
    private final Map<UUID, NameIndex.Identity> globalIdentities = new HashMap<>();
    private final Map<UUID, Map<UUID, NameIndex.Identity>> viewerIdentities = new HashMap<>();
    private boolean closed;
    private int batchDepth;
    private boolean pendingRefresh;

    // Change requests may arrive from any thread; they are drained on the server thread.
    private final Set<UUID> dirtyTargets = ConcurrentHashMap.newKeySet();
    private final Set<Pair> dirtyPairs = ConcurrentHashMap.newKeySet();
    private final Set<UUID> departed = ConcurrentHashMap.newKeySet();
    private volatile boolean dirtyAll = true;
    private volatile boolean dirtyVisibility;
    private final AtomicBoolean flushScheduled = new AtomicBoolean();
    private final List<java.util.function.Consumer<Set<UUID>>> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public NameSnapshots(
            JavaPlugin plugin,
            NameManager names,
            ChatNameManager chat,
            ViewerNameManager viewers,
            NameRewriteService output) {
        this.plugin = plugin;
        this.names = names;
        this.chat = chat;
        this.viewers = viewers;
        this.output = output;
        formatter = new DisplayFormatter(plugin);
        names.setScopedChangeListener(this::changed);
        chat.setScopedChangeListener(this::changed);
        viewers.setScopedChangeListener(this::changed);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        refresh();
    }

    /**
     * Runs {@code listener} on the server thread after viewers' indexes change, with the ids of
     * those viewers. A visibility change between two players reports one viewer.
     */
    public void addListener(java.util.function.Consumer<Set<UUID>> listener) {
        listeners.add(listener);
    }

    public void removeListener(java.util.function.Consumer<Set<UUID>> listener) {
        listeners.remove(listener);
    }

    private void published(Set<UUID> viewers) {
        if (viewers.isEmpty()) return;
        Set<UUID> changed = Set.copyOf(viewers);
        listeners.forEach(listener -> listener.accept(changed));
    }

    public NameIndex forViewer(UUID viewer) {
        return viewer == null ? global : snapshots.getOrDefault(viewer, EMPTY);
    }

    /** Rebuilds every identity, for example after a reload. */
    public void refresh() {
        dirtyAll = true;
        request();
    }

    /** Re-reads one player's names and decorations for every viewer. */
    public void refresh(UUID target) {
        changed(target, null);
    }

    /** Re-reads one scope: a target for everyone, a target for one viewer, or everything. */
    public void changed(UUID target, UUID viewer) {
        if (target == null) dirtyAll = true;
        else if (viewer == null) dirtyTargets.add(target);
        else dirtyPairs.add(new Pair(target, viewer));
        request();
    }

    private void request() {
        if (closed) return;
        if (!Bukkit.isPrimaryThread()) {
            if (flushScheduled.compareAndSet(false, true)) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    flushScheduled.set(false);
                    request();
                });
            }
            return;
        }
        if (batchDepth > 0) {
            pendingRefresh = true;
            return;
        }
        flush();
    }

    private void flush() {
        List<Player> online = new ArrayList<>();
        Set<UUID> leaving = Set.copyOf(departed);
        departed.removeAll(leaving);
        for (Player player : Bukkit.getOnlinePlayers())
            if (!leaving.contains(player.getUniqueId())) online.add(player);
        Map<UUID, Player> byId = new HashMap<>();
        for (Player player : online) byId.put(player.getUniqueId(), player);

        boolean all = dirtyAll;
        dirtyAll = false;
        boolean visibility = dirtyVisibility;
        dirtyVisibility = false;
        Set<UUID> targets = drain(dirtyTargets);
        Set<Pair> pairs = drain(dirtyPairs);

        Set<UUID> affectedViewers = new HashSet<>();
        boolean globalChanged = all || !leaving.isEmpty();
        if (all) {
            globalIdentities.clear();
            viewerIdentities.clear();
            targets = byId.keySet();
        }
        // Forget players that are no longer online, as targets and as viewers.
        if (globalIdentities.keySet().retainAll(byId.keySet())) globalChanged = true;
        viewerIdentities.keySet().retainAll(byId.keySet());
        for (Map<UUID, NameIndex.Identity> perViewer : viewerIdentities.values())
            perViewer.keySet().retainAll(byId.keySet());

        for (UUID id : targets) {
            Player target = byId.get(id);
            if (target == null) continue;
            boolean joined = !globalIdentities.containsKey(id);
            globalIdentities.put(id, identity(target, null));
            for (Map<UUID, NameIndex.Identity> perViewer : viewerIdentities.values()) perViewer.remove(id);
            for (UUID viewerId : overrideViewers(id)) {
                Player viewer = byId.get(viewerId);
                if (viewer != null) viewerIdentities.computeIfAbsent(viewerId, ignored -> new HashMap<>())
                        .put(id, identity(target, viewer));
            }
            if (joined) {
                // A new viewer needs its own overrides for everyone else.
                for (UUID targetId : overrideTargets(id)) {
                    Player other = byId.get(targetId);
                    if (other != null) viewerIdentities.computeIfAbsent(id, ignored -> new HashMap<>())
                            .put(targetId, identity(other, target));
                }
            }
            globalChanged = true;
        }
        for (Pair pair : pairs) {
            Player target = byId.get(pair.target());
            Player viewer = byId.get(pair.viewer());
            if (target == null || viewer == null || targets.contains(pair.target())) {
                if (viewer != null) affectedViewers.add(pair.viewer());
                continue;
            }
            Map<UUID, NameIndex.Identity> perViewer =
                    viewerIdentities.computeIfAbsent(pair.viewer(), ignored -> new HashMap<>());
            if (hasOverride(pair.target(), pair.viewer())) perViewer.put(pair.target(), identity(target, viewer));
            else perViewer.remove(pair.target());
            affectedViewers.add(pair.viewer());
        }

        if (globalChanged || visibility) affectedViewers.addAll(byId.keySet());
        if (globalChanged) global = index(online, null);
        Map<UUID, NameIndex> next = new HashMap<>(snapshots);
        next.keySet().retainAll(byId.keySet());
        for (UUID viewerId : affectedViewers) {
            Player viewer = byId.get(viewerId);
            if (viewer != null) next.put(viewerId, index(online, viewer));
        }
        snapshots = Map.copyOf(next);
        published(affectedViewers);
    }

    private static <T> Set<T> drain(Set<T> source) {
        Set<T> copy = Set.copyOf(source);
        source.removeAll(copy);
        return copy;
    }

    private boolean hasOverride(UUID target, UUID viewer) {
        return names.raw(target, viewer) != null || chat.raw(target, viewer) != null;
    }

    private Set<UUID> overrideViewers(UUID target) {
        Set<UUID> result = new HashSet<>(viewers.viewersWith(NameChannel.NAMETAG, target));
        result.addAll(viewers.viewersWith(NameChannel.CHAT, target));
        return result;
    }

    private Set<UUID> overrideTargets(UUID viewer) {
        Set<UUID> result = new HashSet<>(viewers.targetsFor(NameChannel.NAMETAG, viewer));
        result.addAll(viewers.targetsFor(NameChannel.CHAT, viewer));
        return result;
    }

    private NameIndex index(List<Player> players, Player viewer) {
        Map<UUID, NameIndex.Identity> overrides =
                viewer == null ? Map.of() : viewerIdentities.getOrDefault(viewer.getUniqueId(), Map.of());
        List<NameIndex.Identity> identities = new ArrayList<>(players.size());
        for (Player player : players) {
            NameIndex.Identity identity = overrides.get(player.getUniqueId());
            if (identity == null) identity = globalIdentities.get(player.getUniqueId());
            if (identity == null) continue;
            boolean visible = viewer == null || viewer.canSee(player);
            identities.add(identity.visible() == visible ? identity : withVisibility(identity, visible));
        }
        return new NameIndex(identities);
    }

    private NameIndex.Identity identity(Player player, Player viewer) {
        Component nicknameDisplay = formatter.parseNickname(names.loadNickname(player, viewer));
        String nickname = plain(nicknameDisplay);
        String chatName = plain(formatter.parseNickname(chat.resolveChatName(player, viewer)));
        String preferred = !nickname.equals(player.getName()) ? nickname : chatName;
        boolean customChat =
                chat.hasChatName(player) || (viewer != null && chat.hasChatName(player, viewer));
        Component display =
                customChat
                        ? output.rewritePlayerName(Component.text(player.getName()), player, viewer)
                        : nicknameDisplay;
        return new NameIndex.Identity(
                player.getUniqueId(),
                player.getName(),
                preferred,
                Set.copyOf(new HashSet<>(List.of(nickname, chatName))),
                display,
                true,
                !nicknameDisplay.equals(Component.text(player.getName())),
                customChat ? chatName : nickname);
    }

    private static NameIndex.Identity withVisibility(NameIndex.Identity identity, boolean visible) {
        return new NameIndex.Identity(identity.id(), identity.account(), identity.preferred(),
                identity.aliases(), identity.output(), visible, identity.customProfile(), identity.plainLabel());
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    /** Coalesces every change made inside {@code changes} into one snapshot update. */
    public void batch(Runnable changes) {
        batchDepth++;
        try {
            changes.run();
        } finally {
            if (--batchDepth == 0 && pendingRefresh) {
                pendingRefresh = false;
                request();
            }
        }
    }

    public void reload() {
        formatter.reload();
        refresh();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        departed.remove(event.getPlayer().getUniqueId());
        refresh(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        departed.add(event.getPlayer().getUniqueId());
        request();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVisibility(PlayerChangedWorldEvent event) {
        dirtyVisibility = true;
        request();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHide(PlayerHideEntityEvent event) {
        visibility(event.getPlayer(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShow(PlayerShowEntityEvent event) {
        visibility(event.getPlayer(), event.getEntity());
    }

    private void visibility(Player viewer, org.bukkit.entity.Entity entity) {
        if (closed || !(entity instanceof Player target)) return;
        NameIndex current = snapshots.get(viewer.getUniqueId());
        if (current == null) return;
        List<NameIndex.Identity> next =
                current.identities().stream()
                        .map(
                                identity ->
                                        identity.id().equals(target.getUniqueId())
                                                ? withVisibility(identity, viewer.canSee(target))
                                                : identity)
                        .toList();
        Map<UUID, NameIndex> updated = new HashMap<>(snapshots);
        updated.put(viewer.getUniqueId(), new NameIndex(next));
        snapshots = Map.copyOf(updated);
        published(Set.of(viewer.getUniqueId()));
    }

    @Override
    public void close() {
        closed = true;
        names.setChangeListener(null);
        chat.setChangeListener(null);
        viewers.setChangeListener(null);
        HandlerList.unregisterAll(this);
        listeners.clear();
        global = EMPTY;
        snapshots = Map.of();
        globalIdentities.clear();
        viewerIdentities.clear();
    }
}
