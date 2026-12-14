package org.kkaemok.skkaemok.display;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.*;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.kkaemok.skkaemok.skin.SkinData;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Main-thread updates; packet callbacks read immutable desired snapshots. */
final class ClientPlayerInfo implements AutoCloseable {
    @FunctionalInterface
    interface DisplaySender {
        void send(Player target, Player viewer, Component display);
    }
    /**
     * Runs a task after every packet already queued for the viewer has gone through the
     * pipeline, as the viewer's channel event loop does.
     */
    @FunctionalInterface
    interface ViewerQueue {
        void run(Player viewer, Runnable task);
    }
    record Pair(UUID target, UUID viewer) { }
    record Texture(String value, String signature) { }
    record ProfileState(String name, Set<Texture> textures) {
        ProfileState {
            textures = Set.copyOf(textures);
        }

        static ProfileState of(Player target, String name, SkinData skin) {
            return of(target.getPlayerProfile(), name, skin);
        }

        static ProfileState of(PlayerProfile nativeProfile, String name, SkinData skin) {
            if (skin != null && skin.isValid()) {
                return new ProfileState(name, Set.of(new Texture(skin.getValue(), skin.getSignature())));
            }
            Set<Texture> textures = new HashSet<>();
            for (ProfileProperty property : nativeProfile.getProperties()) {
                if (property.getName().equals("textures")) {
                    textures.add(new Texture(property.getValue(), property.getSignature()));
                }
            }
            return new ProfileState(name, textures);
        }
    }
    record Appearance(ProfileState profile, Component display, boolean rename, boolean reskin) {
        Appearance(ProfileState profile, Component display) {
            this(profile, display, true, true);
        }

        boolean ownsProfile() { return rename || reskin; }
        boolean active() { return ownsProfile() || display != null; }
    }

    private final JavaPlugin plugin;
    private final PacketEventsAPI<?> api;
    private final Map<Pair, Appearance> desired = new ConcurrentHashMap<>();
    private final Map<Pair, Appearance> applied = new ConcurrentHashMap<>();
    private final Map<Pair, PlayerInfo> observed = new ConcurrentHashMap<>();
    /** Pairs whose tab-list name the viewer was sent by someone else, even if it was none. */
    private final Set<Pair> displaySeen = ConcurrentHashMap.newKeySet();
    // A UUID may already belong to a new connection when its previous queue drains.
    private final Map<UUID, Object> sessions = new ConcurrentHashMap<>();
    private final Set<Pair> failed = ConcurrentHashMap.newKeySet();
    private final PacketListenerAbstract listener;
    private final DisplaySender displaySender;
    private volatile ViewerQueue viewerQueue = this::afterQueuedPackets;
    private volatile boolean closed;

    ClientPlayerInfo(JavaPlugin plugin, PacketEventsAPI<?> api) { this(plugin, api, null); }

    ClientPlayerInfo(JavaPlugin plugin, PacketEventsAPI<?> api, DisplaySender displaySender) {
        this.plugin = plugin;
        this.api = api;
        this.displaySender = displaySender == null ? this::sendDisplay : displaySender;
        this.listener = new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                if (closed || event.isCancelled() || (event.getPacketType() != PacketType.Play.Server.PLAYER_INFO_UPDATE
                        && event.getPacketType() != PacketType.Play.Server.PLAYER_INFO_REMOVE)) return;
                try { rewrite(event); }
                catch (RuntimeException ex) {
                    synchronized (ClientPlayerInfo.this) {
                        if (!closed && event.getUser() != null) {
                            UUID viewer = event.getUser().getUUID();
                            desired.keySet().stream().filter(pair -> pair.viewer().equals(viewer)).forEach(failed::add);
                        }
                    }
                    plugin.getLogger().log(Level.SEVERE, "Failed to preserve client player-info overrides", ex);
                }
            }
        };
        api.getEventManager().registerListener(listener);
    }

    static boolean needsProfileRefresh(Appearance previous, Appearance next, ProfileState nativeProfile) {
        if (!next.ownsProfile() && (previous == null || !previous.ownsProfile())) return false;
        return !next.profile().equals(previous == null ? nativeProfile : previous.profile());
    }

    void apply(Player target, Player viewer, String name, Component display, SkinData skin) {
        if (closed || !target.isOnline() || !viewer.isOnline()) return;
        Pair pair = new Pair(target.getUniqueId(), viewer.getUniqueId());
        PlayerProfile nativeProfile = target.getPlayerProfile();
        Appearance next = appearance(target, name, display, skin, nativeProfile);
        Appearance previous = applied.get(pair);
        desired.put(pair, next);
        if (!viewer.canSee(target)) return;
        boolean refresh = failed.remove(pair) || needsProfileRefresh(previous, next, ProfileState.of(nativeProfile, target.getName(), null));
        try {
            if (refresh) refreshProfile(target, viewer, pair, next);
            else if (previous == null ? display != null : !Objects.equals(previous.display(), display)) displaySender.send(target, viewer, display);
            if (!failed.contains(pair)) applied.put(pair, next);
            if (!next.active()) desired.remove(pair, next);
        } catch (Exception ex) {
            if (refresh) failed.add(pair);
            plugin.getLogger().log(Level.SEVERE, "Failed to update client player info", ex);
        }
    }

    private void refreshProfile(Player target, Player viewer, Pair pair, Appearance next) throws ReflectiveOperationException {
        if (!target.equals(viewer) && target.isVisibleByDefault()) {
            try { viewer.hidePlayer(plugin, target); }
            finally { viewer.showPlayer(plugin, target); }
            return;
        }
        UserProfile profile = profile(nativeProfile(target), next);
        boolean listed = viewer.isListed(target);
        int latency = target.getPing();
        GameMode gameMode = GameMode.valueOf(target.getGameMode().name());
        Component fallbackDisplay = serverListName(target);
        boolean tracked = !target.equals(viewer) && target.getTrackedBy().contains(viewer);
        TrackedEntityRefresh.Pairing pairing = tracked ? TrackedEntityRefresh.prepare(target, viewer) : null;
        if (pairing != null) pairing.remove();
        // The entry is rebuilt from what the viewer was last sent, read once packets queued before
        // it (TAB's, say) have been seen, and sent between the entity's removal and its return.
        afterQueued(viewer, pair, () -> {
            // Reuse observed chat/order/hat fields; partial updates never erase them.
            PlayerInfo previous = observed.get(pair);
            PlayerInfo data = previous == null ? new PlayerInfo(target.getUniqueId()) : copy(previous);
            data.setGameProfile(profile);
            data.setListed(listed);
            data.setLatency(latency);
            data.setGameMode(gameMode);
            data.setDisplayName(next.display() == null ? currentDisplay(pair, previous, fallbackDisplay) : next.display());
            if (previous == null) data.setShowHat(true);
            api.getPlayerManager().sendPacketSilently(viewer, new WrapperPlayServerPlayerInfoRemove(target.getUniqueId()));
            EnumSet<Action> actions = EnumSet.of(Action.ADD_PLAYER, Action.INITIALIZE_CHAT, Action.UPDATE_GAME_MODE,
                    Action.UPDATE_LATENCY, Action.UPDATE_LISTED, Action.UPDATE_DISPLAY_NAME);
            ServerVersion version = api.getServerManager().getVersion();
            if (version.isNewerThanOrEquals(ServerVersion.V_1_21_2)) actions.add(Action.UPDATE_LIST_ORDER);
            if (version.isNewerThanOrEquals(ServerVersion.V_1_21_4)) actions.add(Action.UPDATE_HAT);
            api.getPlayerManager().sendPacketSilently(viewer, new WrapperPlayServerPlayerInfoUpdate(actions, data));
        });
        if (pairing != null) pairing.add();
    }

    private void sendDisplay(Player target, Player viewer, Component display) {
        Pair pair = new Pair(target.getUniqueId(), viewer.getUniqueId());
        if (display != null) {
            sendDisplayPacket(viewer, target.getUniqueId(), display);
            return;
        }
        // Giving the name back: restore the value the server or TAB sent last. TAB writes its fresh
        // value on this thread just before (when its custom name is reset), and that packet is still
        // queued, so the value is read only once that packet has been seen.
        Component fallback = serverListName(target);
        afterQueued(viewer, pair, () -> sendDisplayPacket(viewer, pair.target(), currentDisplay(pair, observed.get(pair), fallback)));
    }

    private void sendDisplayPacket(Player viewer, UUID target, Component display) {
        PlayerInfo data = new PlayerInfo(target);
        data.setDisplayName(display);
        api.getPlayerManager().sendPacketSilently(viewer, new WrapperPlayServerPlayerInfoUpdate(Action.UPDATE_DISPLAY_NAME, data));
    }

    /**
     * Runs a send that depends on what the viewer was last sent. Packets written from the server
     * thread wait in the viewer's channel queue, and the listener records them only when they go
     * out, so the read waits for them too. Sends stay in the order they were made.
     */
    private void afterQueued(Player viewer, Pair pair, Runnable send) {
        Object targetSession = sessions.computeIfAbsent(pair.target(), ignored -> new Object());
        Object viewerSession = sessions.computeIfAbsent(pair.viewer(), ignored -> new Object());
        viewerQueue.run(viewer, () -> {
            if (closed || sessions.get(pair.target()) != targetSession
                    || sessions.get(pair.viewer()) != viewerSession) return;
            try {
                send.run();
            } catch (RuntimeException ex) {
                failed.add(pair);
                plugin.getLogger().log(Level.SEVERE, "Failed to update client player info", ex);
            }
        });
    }

    private void afterQueuedPackets(Player viewer, Runnable task) {
        Object channel = api.getPlayerManager().getChannel(viewer);
        if (channel == null) task.run();
        else ChannelHelper.runInEventLoop(channel, task);
    }

    /** Tests stand in for the channel event loop. */
    void viewerQueue(ViewerQueue queue) {
        viewerQueue = queue == null ? this::afterQueuedPackets : queue;
    }

    /**
     * The tab-list name the server or another plugin, such as TAB, last sent this viewer, so
     * dropping an override restores their value, including none; when nothing was seen, the
     * server's own. No name lets the client show the player's name with their team's prefix
     * and suffix, which a plain name in its place would hide.
     */
    private Component currentDisplay(Pair pair, PlayerInfo observed, Component serverListName) {
        return observed != null && displaySeen.contains(pair) ? observed.getDisplayName() : serverListName;
    }

    /** The custom player-list name, or null: Paper gives the plain name when none is set. */
    static Component serverListName(Player target) {
        Component name = target.playerListName();
        return name == null || name.equals(Component.text(target.getName())) ? null : name;
    }

    private void rewrite(PacketSendEvent event) {
        if (closed || event.getUser() == null) return;
        UUID viewer = event.getUser().getUUID();
        if (event.getPacketType() == PacketType.Play.Server.PLAYER_INFO_REMOVE) {
            observeRemove(viewer, new WrapperPlayServerPlayerInfoRemove(event).getProfileIds());
            return;
        }
        WrapperPlayServerPlayerInfoUpdate packet = new WrapperPlayServerPlayerInfoUpdate(event);
        Rewritten rewritten = observe(viewer, packet.getActions(), packet.getEntries());
        if (rewritten == null) return;
        packet.setActions(rewritten.actions());
        packet.setEntries(rewritten.entries());
        event.markForReEncode(true);
    }

    record Rewritten(EnumSet<Action> actions, List<PlayerInfo> entries) { }

    synchronized void observeRemove(UUID viewer, Collection<UUID> targets) {
        if (closed) return;
        for (UUID target : targets) {
            observed.remove(new Pair(target, viewer));
            displaySeen.remove(new Pair(target, viewer));
        }
    }

    /**
     * Records what another sender gave this viewer and applies the viewer's overrides to it.
     * Returns the entries to send instead, or null when the packet goes out unchanged.
     */
    synchronized Rewritten observe(UUID viewer, EnumSet<Action> actions, List<PlayerInfo> entries) {
        if (closed) return null;
        List<PlayerInfo> rewritten = new ArrayList<>();
        boolean changed = false;
        boolean displayAction = false;
        for (PlayerInfo data : entries) {
            Pair pair = new Pair(data.getProfileId(), viewer);
            observed.put(pair, merge(observed.get(pair), data, actions));
            if (actions.contains(Action.ADD_PLAYER) || actions.contains(Action.UPDATE_DISPLAY_NAME)) displaySeen.add(pair);
            Appearance state = desired.get(pair);
            if (state == null || (!actions.contains(Action.ADD_PLAYER) && !actions.contains(Action.UPDATE_DISPLAY_NAME))) {
                rewritten.add(data);
                continue;
            }
            PlayerInfo next = copy(data);
            if (actions.contains(Action.ADD_PLAYER)) next.setGameProfile(profile(data.getGameProfile(), state));
            if (state.display() != null) {
                next.setDisplayName(state.display());
                displayAction |= actions.contains(Action.ADD_PLAYER);
            }
            rewritten.add(next);
            changed = true;
        }
        if (!changed) return null;
        if (displayAction && !actions.contains(Action.UPDATE_DISPLAY_NAME)) {
            actions = EnumSet.copyOf(actions);
            actions.add(Action.UPDATE_DISPLAY_NAME);
            // The action mask applies to every row. An ADD without display data must
            // not turn into a reset for a different player in the same packet.
            for (int i = 0; i < rewritten.size(); i++) {
                PlayerInfo row = rewritten.get(i);
                Pair pair = new Pair(row.getProfileId(), viewer);
                Appearance state = desired.get(pair);
                if (state != null && state.display() != null) continue;
                PlayerInfo preserved = copy(row);
                preserved.setDisplayName(observed.get(pair).getDisplayName());
                rewritten.set(i, preserved);
            }
        }
        return new Rewritten(actions, rewritten);
    }

    static PlayerInfo copy(PlayerInfo entry) {
        PlayerInfo result = new PlayerInfo(entry);
        UserProfile profile = entry.getGameProfile();
        if (profile != null) result.setGameProfile(new UserProfile(profile.getUUID(), profile.getName(), new ArrayList<>(profile.getTextureProperties())));
        return result;
    }

    static PlayerInfo merge(PlayerInfo previous, PlayerInfo delta, Set<Action> actions) {
        PlayerInfo result = previous == null ? new PlayerInfo(delta.getProfileId()) : copy(previous);
        for (Action action : actions) {
            switch (action) {
                case ADD_PLAYER -> result.setGameProfile(copy(delta).getGameProfile());
                case INITIALIZE_CHAT -> result.setChatSession(delta.getChatSession());
                case UPDATE_GAME_MODE -> result.setGameMode(delta.getGameMode());
                case UPDATE_LISTED -> result.setListed(delta.isListed());
                case UPDATE_LATENCY -> result.setLatency(delta.getLatency());
                case UPDATE_DISPLAY_NAME -> result.setDisplayName(delta.getDisplayName());
                case UPDATE_LIST_ORDER -> result.setListOrder(delta.getListOrder());
                case UPDATE_HAT -> result.setShowHat(delta.isShowHat());
            }
        }
        return result;
    }

    private static UserProfile nativeProfile(Player target) {
        List<TextureProperty> properties = target.getPlayerProfile().getProperties().stream()
                .map(property -> new TextureProperty(property.getName(), property.getValue(), property.getSignature())).toList();
        return new UserProfile(target.getUniqueId(), target.getName(), properties);
    }

    static UserProfile profile(UserProfile original, Appearance desired) {
        List<TextureProperty> properties = new ArrayList<>();
        for (TextureProperty property : original.getTextureProperties()) {
            if (!desired.reskin() || !property.getName().equals("textures")) properties.add(property);
        }
        if (desired.reskin()) for (Texture texture : desired.profile().textures()) properties.add(new TextureProperty("textures", texture.value(), texture.signature()));
        return new UserProfile(original.getUUID(), desired.rename() ? desired.profile().name() : original.getName(), properties);
    }

    void prepare(Player target, Player viewer, String name, Component display, SkinData skin, PlayerProfile nativeProfile) {
        if (closed) return;
        Pair pair = new Pair(target.getUniqueId(), viewer.getUniqueId());
        failed.remove(pair);
        desired.put(pair, appearance(target, name, display, skin, nativeProfile));
    }

    private static Appearance appearance(Player target, String name, Component display, SkinData skin, PlayerProfile nativeProfile) {
        return new Appearance(ProfileState.of(nativeProfile, name, skin), display, !name.equals(target.getName()), skin != null && skin.isValid());
    }

    boolean hasState(UUID target) {
        return applied.keySet().stream().anyMatch(pair -> pair.target().equals(target))
                || desired.keySet().stream().anyMatch(pair -> pair.target().equals(target));
    }

    void nativeRefreshComplete(Player target, Collection<? extends Player> viewers) {
        for (Player viewer : viewers) {
            Pair pair = new Pair(target.getUniqueId(), viewer.getUniqueId());
            Appearance next = desired.get(pair);
            if (next != null && viewer.canSee(target) && !failed.contains(pair)) applied.put(pair, next);
        }
    }

    synchronized void remove(UUID id) {
        sessions.remove(id);
        desired.keySet().removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        applied.keySet().removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        observed.keySet().removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        displaySeen.removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        failed.removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
    }

    @Override public void close() {
        synchronized (this) { closed = true; sessions.clear(); desired.clear(); applied.clear(); observed.clear(); displaySeen.clear(); failed.clear(); }
        api.getEventManager().unregisterListener(listener);
    }
}
