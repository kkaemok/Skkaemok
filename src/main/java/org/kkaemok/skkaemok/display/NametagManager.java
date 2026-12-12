package org.kkaemok.skkaemok.display;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.ScoreBoardTeamInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Team;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.kkaemok.skkaemok.integration.LuckPermsHook;
import org.kkaemok.skkaemok.integration.TabCustomNameBridge;
import org.kkaemok.skkaemok.integration.TabIntegration;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.skin.SkinData;
import org.kkaemok.skkaemok.skin.SkinManager;
import org.kkaemok.skkaemok.tablist.TablistNameManager;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

public final class NametagManager {
    private record DisplayParts(String profileName,
                                Component tabListName,
                                Component prefix,
                                Component suffix,
                                String tabCustomName,
                                VanillaTeamService.TeamInfo sourceTeam,
                                SkinData skinData,
                                boolean manageTeam) {
    }

    private record DisplayDecoration(Component prefix,
                                     Component suffix,
                                     Component luckPermsPrefix,
                                     Component luckPermsSuffix,
                                     boolean luckPerms) {
    }

    private record ActiveDisplay() {
    }

    private final JavaPlugin plugin;
    private final PacketEventsAPI<?> packetApi;
    private final TabIntegration tabIntegration;
    private final LuckPermsHook luckPermsHook;
    private final TabCustomNameBridge tabCustomNameBridge;
    private final NameManager nameManager;
    private final SkinManager skinManager;
    private final TablistNameManager tablistNameManager;
    private final VanillaTeamService vanillaTeamService;
    private final DisplayFormatter formatter;
    private final ConcurrentHashMap<UUID, String> teamNames;
    private final ConcurrentHashMap<UUID, Set<String>> viewerTeams;
    private final ConcurrentHashMap<ClientPlayerInfo.Pair, BukkitTask> priorityTasks;
    private final ConcurrentHashMap<UUID, BukkitTask> globalPriorityTasks = new ConcurrentHashMap<>();
    private final ClientPlayerInfo clientPlayerInfo;
    private final NicknameNametag nicknameNametags = new NicknameNametag();
    private record TeamState(String entry, Component prefix, Component suffix, VanillaTeamService.TeamInfo source) { }
    private final ConcurrentHashMap<ClientPlayerInfo.Pair, TeamState> appliedTeams = new ConcurrentHashMap<>();
    /** Per viewer, the entries Skkaemok's synthetic teams hold on that client, and their targets. */
    private final ConcurrentHashMap<UUID, ConcurrentHashMap<String, UUID>> clientEntries = new ConcurrentHashMap<>();
    /** Pairs whose entry another sender moved into its own team on the viewer's client. */
    private final Set<ClientPlayerInfo.Pair> displacedEntries = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean reassertScheduled = new AtomicBoolean();
    /** Session-only: target/viewer pairs whose nametag the viewer does not see. */
    private final Set<ClientPlayerInfo.Pair> hiddenNametags = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, ActiveDisplay> activeDisplays;
    private final ConcurrentHashMap<UUID, VanillaTeamService.TeamInfo> mirroredTeamState;
    private final AtomicBoolean teamRefreshScheduled;
    private final PacketListenerAbstract scoreboardTeamListener;
    private volatile Runnable vanillaTeamRefreshCallback;
    private BukkitTask teamPollTask;

    public NametagManager(JavaPlugin plugin,
                          TabIntegration tabIntegration,
                          LuckPermsHook luckPermsHook,
                          TabCustomNameBridge tabCustomNameBridge,
                          NameManager nameManager,
                          SkinManager skinManager,
                          TablistNameManager tablistNameManager,
                          VanillaTeamService vanillaTeamService) {
        if (plugin == null || tabIntegration == null || luckPermsHook == null
                || tabCustomNameBridge == null || nameManager == null || skinManager == null
                || tablistNameManager == null || vanillaTeamService == null) {
            throw new IllegalStateException("Plugin instance cannot be null");
        }
        this.plugin = plugin;
        this.tabIntegration = tabIntegration;
        this.luckPermsHook = luckPermsHook;
        this.tabCustomNameBridge = tabCustomNameBridge;
        this.nameManager = nameManager;
        this.skinManager = skinManager;
        this.tablistNameManager = tablistNameManager;
        this.vanillaTeamService = vanillaTeamService;
        this.formatter = new DisplayFormatter(plugin);
        this.teamNames = new ConcurrentHashMap<>();
        this.viewerTeams = new ConcurrentHashMap<>();
        this.priorityTasks = new ConcurrentHashMap<>();
        this.activeDisplays = new ConcurrentHashMap<>();
        this.mirroredTeamState = new ConcurrentHashMap<>();
        this.teamRefreshScheduled = new AtomicBoolean();
        this.vanillaTeamRefreshCallback = this::refreshVanillaTeams;
        this.packetApi = PacketEvents.getAPI();
        this.clientPlayerInfo = new ClientPlayerInfo(plugin, packetApi);
        this.scoreboardTeamListener = new PacketListenerAbstract(PacketListenerPriority.MONITOR) {
            @Override public void onPacketSend(PacketSendEvent event) {
                if (event.isCancelled() || event.getPacketType() != PacketType.Play.Server.TEAMS) return;
                scheduleVanillaTeamRefresh();
                UUID viewer = event.getUser() == null ? null : event.getUser().getUUID();
                Map<String, UUID> entries = viewer == null ? null : clientEntries.get(viewer);
                if (entries == null || entries.isEmpty()) return;
                WrapperPlayServerTeams packet = new WrapperPlayServerTeams(event);
                observeTeamPacket(viewer, packet.getTeamName(), packet.getTeamMode(), packet.getPlayers());
            }
        };
        packetApi.getEventManager().registerListener(scoreboardTeamListener);
        restartTeamPolling();
        // TAB drops API names when it reloads or loads a player again; give them back.
        tabCustomNameBridge.onTabLoad(
                () -> Bukkit.getOnlinePlayers().forEach(this::refreshDecorations),
                id -> {
                    Player player = Bukkit.getPlayer(id);
                    if (player != null) refreshDecorations(player);
                });
    }

    public void reload() {
        cancelPriorityTasks();
        formatter.reload();
        restartTeamPolling();
    }

    public void updateForAllViewers(Player target) {
        if (deferToServerThread(() -> updateForAllViewers(target))) return;
        applyForAllViewers(target, true);
    }

    public void refreshDecorations(Player target) {
        if (deferToServerThread(() -> refreshDecorations(target))) return;
        applyForAllViewers(target, false);
    }

    /**
     * Profile allocation state is confined to the server thread. Calls from LuckPerms,
     * PacketEvents or other plugin threads are re-run there, as refreshVanillaTeams does.
     */
    private boolean deferToServerThread(Runnable task) {
        if (Bukkit.isPrimaryThread()) return false;
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, task);
        return true;
    }

    public void reserveAccountName(Player joining) {
        if (deferToServerThread(() -> reserveAccountName(joining))) return;
        for (var pair : nicknameNametags.conflicts(joining.getUniqueId(), joining.getName())) {
            Player target = Bukkit.getPlayer(pair.target());
            Player viewer = Bukkit.getPlayer(pair.viewer());
            if (target != null && viewer != null && viewer.isOnline()) {
                applyForViewer(target, viewer, buildParts(target, viewer));
            }
        }
    }

    /**
     * The 16-unit profile name this viewer's client receives for the target. It can be a
     * formatting-only token. Returns null off the server thread, where allocations are not readable.
     */
    public String profileName(Player target, Player viewer) {
        if (target == null || viewer == null || !Bukkit.isPrimaryThread()) return null;
        String allocated = nicknameNametags.profileName(
                new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()));
        return allocated == null ? target.getName() : allocated;
    }

    /**
     * Hides or shows the target's nametag for one viewer through that viewer's synthetic team,
     * which mirrors the real team with NAME_TAG_VISIBILITY set to never. The real team is not
     * changed. The state lasts until either player leaves or the plugin is disabled.
     */
    public void setNametagHidden(Player target, Player viewer, boolean hidden) {
        if (target == null || viewer == null) return;
        if (deferToServerThread(() -> setNametagHidden(target, viewer, hidden))) return;
        ClientPlayerInfo.Pair pair = new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId());
        boolean changed = hidden ? hiddenNametags.add(pair) : hiddenNametags.remove(pair);
        if (!changed || !target.isOnline() || !viewer.isOnline()) return;
        applyForViewer(target, viewer, buildParts(new TargetContext(target), viewer));
    }

    public boolean isNametagHidden(Player target, Player viewer) {
        return target != null && viewer != null && hiddenNametags.contains(
                new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()));
    }

    /**
     * Removing a synthetic team also drops its entry from every team on that client, so the
     * entry is put back into its real team when the viewer shows the main scoreboard.
     */
    private void rejoinSourceTeam(Player viewer, Player target, VanillaTeamService.TeamInfo source) {
        if (source == null || !source.hasTeam()) return;
        var main = vanillaTeamService.mainScoreboard();
        if (main == null || viewer.getScoreboard() != main) return;
        try {
            packetApi.getPlayerManager().sendPacketSilently(viewer,
                    createTeamPacket(source.sourceTeamName(), 3, null, Collections.singletonList(target.getName())));
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to restore real team membership", ex);
        }
    }

    public boolean hasClientState(Player target) {
        return target != null && clientPlayerInfo.hasState(target.getUniqueId());
    }

    public void updateNativeProfile(Player target, com.destroystokyo.paper.profile.PlayerProfile profile) {
        if (deferToServerThread(() -> updateNativeProfile(target, profile))) return;
        TargetContext context = new TargetContext(target);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            DisplayParts parts = buildParts(context, viewer);
            clientPlayerInfo.prepare(target, viewer, parts.profileName(), parts.tabListName(), parts.skinData(), profile);
        }
        target.setPlayerProfile(profile);
        clientPlayerInfo.nativeRefreshComplete(target, Bukkit.getOnlinePlayers());
        updateForAllViewers(target);
    }

    public void updateForViewer(Player target, Player viewer) {
        if (deferToServerThread(() -> updateForViewer(target, viewer))) return;
        if (target == null || viewer == null || !target.isOnline() || !viewer.isOnline()) {
            return;
        }
        TargetContext context = new TargetContext(target);
        DisplayParts globalParts = buildParts(context, null);
        rememberActiveDisplay(target, globalParts);
        applyForViewer(target, viewer, buildParts(context, viewer));
        schedulePriorityReapply(target, viewer);
    }

    // Compatibility entry points retained for existing internal and external callers.
    public void updateForAllViewers(Player target, String ignoredName) {
        updateForAllViewers(target);
    }

    public void updateForViewer(Player target, Player viewer, String ignoredName) {
        updateForViewer(target, viewer);
    }

    public void updateForAllViewers(Player target, String ignoredName, SkinData ignoredSkin) {
        updateForAllViewers(target);
    }

    public void updateForViewer(Player target, Player viewer, String ignoredName, SkinData ignoredSkin) {
        updateForViewer(target, viewer);
    }

    public void updateForAllViewers(Player target,
                                    String ignoredName,
                                    boolean ignoredNicknameActive,
                                    SkinData ignoredSkin) {
        updateForAllViewers(target);
    }

    public void updateForViewer(Player target,
                                Player viewer,
                                String ignoredName,
                                boolean ignoredNicknameActive,
                                SkinData ignoredSkin) {
        updateForViewer(target, viewer);
    }

    private void applyForAllViewers(Player target, boolean schedulePriority) {
        if (target == null || !target.isOnline()) {
            return;
        }
        TargetContext context = new TargetContext(target);
        DisplayParts globalParts = buildParts(context, null);
        rememberActiveDisplay(target, globalParts);
        context.readTabOwnership(applyTabCustomName(target, globalParts));

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            applyForViewer(target, viewer, buildParts(context, viewer));
        }
        discardUnusedTeamName(target);

        if (schedulePriority) {
            schedulePriorityReapply(target);
        }
    }

    private void applyForViewer(Player target, Player viewer, DisplayParts parts) {
        applyForViewer(target, viewer, parts, false);
    }

    private void applyForViewer(Player target, Player viewer, DisplayParts parts, boolean reapplyTeam) {
        if (parts.manageTeam()) {
            updateTeamForViewer(viewer, target, parts.profileName(), parts.prefix(), parts.suffix(), parts.sourceTeam(), reapplyTeam);
        } else {
            ClientPlayerInfo.Pair pair = new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId());
            TeamState previous = appliedTeams.get(pair);
            removeTeamForViewer(viewer, teamNames.get(target.getUniqueId()));
            // The synthetic team held the real account entry, which left its real team on that
            // client; put it back, as when the last decoration or a hidden nametag goes away.
            if (previous != null && !appliedTeams.containsKey(pair) && previous.entry().equals(target.getName())) {
                rejoinSourceTeam(viewer, target, parts.sourceTeam());
            }
        }

        clientPlayerInfo.apply(target, viewer, parts.profileName(), parts.tabListName(), parts.skinData());
    }

    public void removePlayer(Player player) {
        if (player == null) {
            return;
        }
        if (deferToServerThread(() -> removePlayer(player))) return;
        UUID id = player.getUniqueId();
        BukkitTask globalTask = globalPriorityTasks.remove(id);
        if (globalTask != null) globalTask.cancel();
        priorityTasks.entrySet().removeIf(entry -> {
            if (!entry.getKey().target().equals(id) && !entry.getKey().viewer().equals(id)) return false;
            entry.getValue().cancel();
            return true;
        });
        clientPlayerInfo.remove(id);
        nicknameNametags.remove(id);
        appliedTeams.keySet().removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        clientEntries.remove(id);
        clientEntries.values().forEach(entries -> entries.values().removeIf(id::equals));
        displacedEntries.removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        hiddenNametags.removeIf(pair -> pair.target().equals(id) || pair.viewer().equals(id));
        removeTeam(player);
        viewerTeams.remove(player.getUniqueId());
        activeDisplays.remove(player.getUniqueId());
        mirroredTeamState.remove(player.getUniqueId());
        tabCustomNameBridge.resetCustomTabName(player);
    }

    public void close() {
        tabCustomNameBridge.close();
        clientPlayerInfo.close();
        packetApi.getEventManager().unregisterListener(scoreboardTeamListener);
        if (teamPollTask != null) {
            teamPollTask.cancel();
            teamPollTask = null;
        }
        cancelPriorityTasks();
        for (String teamName : teamNames.values()) {
            forgetTeamForViewers(teamName);
        }
        teamNames.clear();
        viewerTeams.clear();
        activeDisplays.clear();
        mirroredTeamState.clear();
        appliedTeams.clear();
        clientEntries.clear();
        displacedEntries.clear();
        hiddenNametags.clear();
        nicknameNametags.clear();
        teamRefreshScheduled.set(false);
    }

    public void setVanillaTeamRefreshCallback(Runnable callback) {
        vanillaTeamRefreshCallback = callback == null ? this::refreshVanillaTeams : callback;
    }

    /**
     * Compares only players whose current display depends on vanilla team state.
     * This is called once after a burst of outgoing vanilla scoreboard-team packets.
     */
    public Set<Player> refreshVanillaTeams() {
        if (!Bukkit.isPrimaryThread()) {
            scheduleVanillaTeamRefresh();
            return Collections.emptySet();
        }

        Set<Player> changedPlayers = new HashSet<>();
        for (var entry : activeDisplays.entrySet()) {
            UUID playerId = entry.getKey();
            Player target = Bukkit.getPlayer(playerId);
            if (target == null || !target.isOnline()) {
                activeDisplays.remove(playerId, entry.getValue());
                mirroredTeamState.remove(playerId);
                continue;
            }

            VanillaTeamService.TeamInfo current = vanillaTeamService.getInfo(target);
            VanillaTeamService.TeamInfo previous = mirroredTeamState.get(playerId);
            if (current.equals(previous)) {
                continue;
            }
            changedPlayers.add(target);

            TargetContext context = new TargetContext(target);
            DisplayParts globalParts = buildParts(context, null);
            mirroredTeamState.put(playerId, globalParts.sourceTeam());
            context.readTabOwnership(applyTabCustomName(target, globalParts));

            for (Player viewer : Bukkit.getOnlinePlayers()) {
                DisplayParts parts = buildParts(context, viewer);
                if (parts.manageTeam()) {
                    updateTeamForViewer(viewer, target, parts.profileName(), parts.prefix(), parts.suffix(), parts.sourceTeam());
                } else {
                    removeTeamForViewer(viewer, teamNames.get(playerId));
                }

                // A direct custom tablist name is carried by PLAYER_INFO rather than
                // the scoreboard team, so it must be resent when team decoration changes.
                if (parts.tabListName() != null) {
                    clientPlayerInfo.apply(target, viewer, parts.profileName(), parts.tabListName(), parts.skinData());
                }
            }
            discardUnusedTeamName(target);
        }
        return changedPlayers;
    }

    public boolean hasManagedDecoration(Player target) {
        if (target == null) {
            return false;
        }
        VanillaTeamService.TeamInfo teamInfo = vanillaTeamService.getInfo(target);
        return resolveDecoration(target, teamInfo).luckPerms();
    }

    private void rememberActiveDisplay(Player target, DisplayParts parts) {
        UUID playerId = target.getUniqueId();
        boolean dependsOnTeam = nameManager.hasAnyNickname(target)
                || tablistNameManager.hasAnyTablistName(target)
                || parts.manageTeam();
        if (!dependsOnTeam) {
            activeDisplays.remove(playerId);
            mirroredTeamState.remove(playerId);
            return;
        }

        activeDisplays.put(playerId, new ActiveDisplay());
        mirroredTeamState.put(playerId, parts.sourceTeam());
    }

    private void scheduleVanillaTeamRefresh() {
        if (!plugin.isEnabled() || !teamRefreshScheduled.compareAndSet(false, true)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            teamRefreshScheduled.set(false);
            vanillaTeamRefreshCallback.run();
        });
    }

    /**
     * A team packet Skkaemok did not send, such as TAB's after /tab reload, moves its entries
     * out of any other team on that client, Skkaemok's synthetic team included, which would
     * show a hidden nametag or drop a decoration. Such entries are put back on the next tick.
     * Skkaemok's own team packets skip this listener, so putting an entry back never triggers
     * another round.
     */
    void observeTeamPacket(UUID viewer, String teamName, TeamMode mode, Collection<String> players) {
        if (mode != TeamMode.CREATE && mode != TeamMode.ADD_ENTITIES) return;
        Map<String, UUID> entries = clientEntries.get(viewer);
        if (entries == null || players == null) return;
        boolean displaced = false;
        for (String player : players) {
            UUID target = entries.get(player);
            if (target == null || teamName.equals(teamNames.get(target))) continue;
            displaced |= displacedEntries.add(new ClientPlayerInfo.Pair(target, viewer));
        }
        if (displaced && plugin.isEnabled() && reassertScheduled.compareAndSet(false, true)) {
            Bukkit.getScheduler().runTask(plugin, this::reassertDisplacedEntries);
        }
    }

    private void reassertDisplacedEntries() {
        reassertScheduled.set(false);
        List<ClientPlayerInfo.Pair> pairs = List.copyOf(displacedEntries);
        displacedEntries.removeAll(pairs);
        for (ClientPlayerInfo.Pair pair : pairs) {
            Player viewer = Bukkit.getPlayer(pair.viewer());
            TeamState state = appliedTeams.get(pair);
            String teamName = teamNames.get(pair.target());
            Set<String> teams = viewerTeams.get(pair.viewer());
            if (viewer == null || !viewer.isOnline() || state == null || teamName == null
                    || teams == null || !teams.contains(teamName)) continue;
            try {
                packetApi.getPlayerManager().sendPacketSilently(viewer,
                        createTeamPacket(teamName, 3, null, Collections.singletonList(state.entry())));
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to restore nametag team membership", ex);
            }
        }
    }

    private void rememberTeam(ClientPlayerInfo.Pair pair, TeamState state) {
        TeamState previous = appliedTeams.put(pair, state);
        ConcurrentHashMap<String, UUID> entries = clientEntries.computeIfAbsent(pair.viewer(), ignored -> new ConcurrentHashMap<>());
        if (previous != null && !previous.entry().equals(state.entry())) entries.remove(previous.entry(), pair.target());
        entries.put(state.entry(), pair.target());
    }

    private void forgetTeam(ClientPlayerInfo.Pair pair) {
        TeamState previous = appliedTeams.remove(pair);
        if (previous == null) return;
        ConcurrentHashMap<String, UUID> entries = clientEntries.get(pair.viewer());
        if (entries != null) entries.remove(previous.entry(), pair.target());
    }

    private void restartTeamPolling() {
        if (teamPollTask != null) {
            teamPollTask.cancel();
            teamPollTask = null;
        }
        long interval = plugin.getConfig().getLong("vanilla-team-sync.fallback-interval-ticks", 20L);
        if (interval <= 0L) {
            return;
        }
        interval = Math.max(10L, interval);
        teamPollTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> vanillaTeamRefreshCallback.run(),
                interval,
                interval
        );
    }

    /**
     * Gives TAB the shared custom name, or takes Skkaemok's back. Returns whether TAB took the
     * name, or null when there was none to give.
     */
    private Boolean applyTabCustomName(Player target, DisplayParts parts) {
        if (parts.tabCustomName() != null) {
            return tabCustomNameBridge.setCustomTabName(target, parts.tabCustomName());
        }
        tabCustomNameBridge.resetCustomTabName(target);
        return null;
    }

    /**
     * Everything in a display update that does not depend on the viewer: vanilla team,
     * LuckPerms meta and the nametag template, the global nickname component, and the
     * composed tablist component for viewers without their own tablist override.
     */
    private final class TargetContext {
        final Player target;
        final VanillaTeamService.TeamInfo teamInfo;
        final DisplayDecoration decoration;
        final boolean manageDisplay;
        final boolean useTabCustomName;
        /**
         * TAB formats this player's tab-list name, so viewers without an override get TAB's.
         * Read again after each write to TAB: a name TAB did not take is sent directly.
         */
        boolean tabFormatsName;
        final boolean managesTabListNames;
        final boolean hasGlobalTablistName;
        final String globalNickname;
        final String globalTablistName;
        final String viewerTabTemplate;
        private Component globalNicknameComponent;
        private Component sharedViewerTabList;

        TargetContext(Player target) {
            this.target = target;
            teamInfo = vanillaTeamService.getInfo(target);
            decoration = resolveDecoration(target, teamInfo);
            manageDisplay = tabIntegration.shouldManageDisplay();
            useTabCustomName = tabIntegration.shouldUseTabCustomTabName();
            managesTabListNames = tabIntegration.managesTabListNames();
            readTabOwnership(null);
            hasGlobalTablistName = tablistNameManager.hasTablistName(target);
            globalNickname = nameManager.getRawNickname(target);
            globalTablistName = tablistNameManager.resolveTablistName(target, null);
            viewerTabTemplate = plugin.getConfig().getString("output.tablist", TablistPresentation.DEFAULT_TEMPLATE);
        }

        /** {@code written}: whether TAB just took the shared name, or null when none was written. */
        void readTabOwnership(Boolean written) {
            tabFormatsName = useTabCustomName && managesTabListNames && !Boolean.FALSE.equals(written)
                    && tabCustomNameBridge.formatsTabList(target);
        }

        Component nickname(String raw) {
            if (raw != globalNickname) return formatter.parseNickname(raw);
            if (globalNicknameComponent == null) globalNicknameComponent = formatter.parseNickname(raw);
            return globalNicknameComponent;
        }

        Component tabList(String template, String effectiveName, boolean shared) {
            if (shared && sharedViewerTabList != null) return sharedViewerTabList;
            Component composed = TablistPresentation.compose(
                    template,
                    teamInfo.prefix(),
                    decoration.luckPermsPrefix(),
                    formatter.parseNickname(effectiveName),
                    decoration.luckPermsSuffix(),
                    teamInfo.suffix(),
                    Component.text(target.getName()),
                    teamInfo.color(),
                    formatter::parseOutput
            );
            if (shared) sharedViewerTabList = composed;
            return composed;
        }
    }

    private DisplayParts buildParts(Player target, Player viewer) {
        return buildParts(new TargetContext(target), viewer);
    }

    private DisplayParts buildParts(TargetContext context, Player viewer) {
        Player target = context.target;
        VanillaTeamService.TeamInfo teamInfo = context.teamInfo;
        String viewerName = viewer == null ? null : nameManager.getRawNickname(target, viewer);
        String customName = viewerName != null ? viewerName : context.globalNickname;
        boolean nicknameActive = customName != null;
        boolean hasGlobalTablistName = context.hasGlobalTablistName;
        String viewerTablistName = viewer == null ? null : tablistNameManager.getRawTablistName(target, viewer);
        boolean hasViewerTablistName = viewerTablistName != null;
        boolean hasTablistName = hasGlobalTablistName || hasViewerTablistName;
        boolean useTabCustomName = context.useTabCustomName;

        DisplayDecoration decoration = context.decoration;
        boolean manageDisplay = context.manageDisplay;
        String effectiveTablistName = hasViewerTablistName ? viewerTablistName : context.globalTablistName;
        boolean shouldUseCustomProfileName = nicknameActive && manageDisplay;
        NicknameNametag.Parts nickname = viewer == null
                ? new NicknameNametag.Parts(Component.empty(), target.getName(), Component.empty())
                : nicknameNametags.resolve(
                        new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()),
                        target.getName(),
                        shouldUseCustomProfileName ? context.nickname(customName) : null,
                        candidate -> conflictsWithOtherOnlinePlayer(target, candidate));
        String profileName = nickname.profileName();

        boolean globalTemplate = useTabCustomName && viewer == null;
        String tabTemplate = globalTemplate ? tabIntegration.getCustomNameFormat() : context.viewerTabTemplate;
        // TAB expands %placeholders% in custom names. The admin's template may use them, but a
        // name a player chose must not, so its percent signs become full-width ones for TAB.
        String tabListName = globalTemplate && effectiveTablistName != null
                ? effectiveTablistName.replace('%', '\uFF05')
                : effectiveTablistName;
        Component tabList = context.tabList(tabTemplate, tabListName, !globalTemplate && !hasViewerTablistName);
        boolean nametagHidden = viewer != null && hiddenNametags.contains(
                new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()));
        boolean shouldManageTeam = !profileName.equals(target.getName()) || decoration.luckPerms() || nametagHidden;
        boolean shouldApplyTabCustomName = viewer == null && ((nicknameActive && manageDisplay)
                || hasGlobalTablistName
                || teamInfo.hasDecoration());
        // PLAYER_INFO falls back to the profile name when displayName is null.
        // A nametag/profile rewrite must therefore carry the independently
        // resolved tablist component even when no tablist override is stored.
        // While TAB formats the tab list, it is the only writer of the shared name: viewers
        // without their own tab-list override keep what TAB sends.
        boolean tabOwnsViewerName = !context.managesTabListNames
                || (viewer != null && context.tabFormatsName && !hasViewerTablistName);
        boolean shouldSendTabListName = !tabOwnsViewerName && (TablistPresentation.requiresExplicitDisplayName(
                profileName,
                effectiveTablistName,
                hasTablistName
        ) || TablistPresentation.usesLuckPerms(tabTemplate, decoration.luckPerms()));
        String tabCustomName = useTabCustomName && shouldApplyTabCustomName
                ? formatter.serializeAmpersand(tabList)
                : null;

        return new DisplayParts(
                profileName,
                shouldSendTabListName ? tabList : null,
                decoration.prefix().append(nickname.prefix()),
                nickname.suffix().append(decoration.suffix()),
                tabCustomName,
                nametagHidden ? teamInfo.withNameTagVisibility(Team.OptionStatus.NEVER) : teamInfo,
                skinManager.resolveSkin(target, viewer),
                shouldManageTeam
        );
    }

    private DisplayDecoration resolveDecoration(Player target, VanillaTeamService.TeamInfo teamInfo) {
        String luckPermsPrefixRaw = luckPermsHook.getPrefix(target.getUniqueId());
        String luckPermsSuffixRaw = luckPermsHook.getSuffix(target.getUniqueId());
        boolean hasLuckPermsDecoration = hasText(luckPermsPrefixRaw) || hasText(luckPermsSuffixRaw);

        Component luckPermsPrefix = formatter.parseLuckPerms(luckPermsPrefixRaw);
        Component luckPermsSuffix = formatter.parseLuckPerms(luckPermsSuffixRaw);
        String template = plugin.getConfig().getString(
                "output.nametag",
                NametagComposition.DEFAULT_TEMPLATE
        );
        NametagComposition.Parts composition = NametagComposition.compose(
                template,
                teamInfo.prefix(),
                luckPermsPrefix,
                luckPermsSuffix,
                teamInfo.suffix(),
                Component.text(target.getName()),
                formatter::parseOutput
        );

        return new DisplayDecoration(
                composition.prefix(),
                composition.suffix(),
                luckPermsPrefix,
                luckPermsSuffix,
                hasLuckPermsDecoration
        );
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private void schedulePriorityReapply(Player target) {
        UUID id = target.getUniqueId();
        BukkitTask previous = globalPriorityTasks.remove(id);
        if (previous != null) previous.cancel();
        int delay = tabIntegration.getReapplyDelayTicks();
        if (tabIntegration.isReapplyEnabled() && delay > 0) {
            globalPriorityTasks.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
                globalPriorityTasks.remove(id);
                Player current = Bukkit.getPlayer(id);
                if (current == null || !plugin.isEnabled()) return;
                boolean tabOwned = tabCustomNameBridge.formatsTabList(current);
                Boolean written = applyTabCustomName(current, buildParts(current, null));
                // TAB took or refused the name since the last update: the viewers' names change hands.
                if (tabOwned != (!Boolean.FALSE.equals(written) && tabCustomNameBridge.formatsTabList(current)))
                    refreshDecorations(current);
            }, delay));
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            schedulePriorityReapply(target, viewer);
        }
    }

    private void schedulePriorityReapply(Player target, Player viewer) {
        ClientPlayerInfo.Pair pair = new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId());
        BukkitTask previous = priorityTasks.remove(pair);
        if (previous != null) previous.cancel();
        int delay = tabIntegration.getReapplyDelayTicks();
        if (!tabIntegration.isReapplyEnabled() || delay <= 0
                || (!nameManager.hasAnyNickname(target) && !tablistNameManager.hasAnyTablistName(target))) return;
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            priorityTasks.remove(pair);
            Player currentTarget = Bukkit.getPlayer(pair.target());
            Player currentViewer = Bukkit.getPlayer(pair.viewer());
            if (currentTarget == null || currentViewer == null || !plugin.isEnabled()) return;
            // Resolve current values at execution time, never capture stale parts.
            applyForViewer(currentTarget, currentViewer, buildParts(currentTarget, currentViewer), true);
        }, delay);
        priorityTasks.put(pair, task);
    }

    private void cancelPriorityTasks() {
        globalPriorityTasks.values().forEach(BukkitTask::cancel);
        globalPriorityTasks.clear();
        priorityTasks.values().forEach(BukkitTask::cancel);
        priorityTasks.clear();
    }

    private void updateTeamForViewer(Player viewer,
                                     Player target,
                                     String entryName,
                                     Component prefix,
                                     Component suffix,
                                     VanillaTeamService.TeamInfo sourceTeam) {
        updateTeamForViewer(viewer, target, entryName, prefix, suffix, sourceTeam, false);
    }

    private void updateTeamForViewer(Player viewer,
                                     Player target,
                                     String entryName,
                                     Component prefix,
                                     Component suffix,
                                     VanillaTeamService.TeamInfo sourceTeam,
                                     boolean reapplyEntry) {
        if (viewer == null || target == null || entryName == null || !viewer.isOnline()) {
            return;
        }

        String teamName = teamNames.computeIfAbsent(target.getUniqueId(), this::createTeamName);
        if (conflictsWithOtherOnlinePlayer(target, entryName)) {
            removeTeamForViewer(viewer, teamName);
            return;
        }

        Set<String> teams = viewerTeams.computeIfAbsent(viewer.getUniqueId(), ignored -> ConcurrentHashMap.newKeySet());
        ClientPlayerInfo.Pair pair = new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId());
        TeamState next = new TeamState(entryName, prefix, suffix, sourceTeam);
        TeamState previous = appliedTeams.get(pair);
        if (next.equals(previous) && teams.contains(teamName)) {
            if (reapplyEntry) {
                try {
                    // TAB may have reassigned this entry after our original update.
                    packetApi.getPlayerManager().sendPacketSilently(viewer,
                            createTeamPacket(teamName, 3, null, Collections.singletonList(entryName)));
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.SEVERE, "Failed to reapply nametag team membership", ex);
                }
            }
            return;
        }
        boolean sameEntry = previous != null && previous.entry().equals(entryName) && teams.contains(teamName);
        if (!sameEntry && teams.remove(teamName)) {
            sendTeamRemovePacket(viewer, teamName);
        }

        try {
            WrapperPlayServerTeams packet = createTeamPacket(
                    teamName,
                    sameEntry ? 2 : 0,
                    createTeamParameters(prefix, suffix, sourceTeam),
                    sameEntry ? Collections.emptyList() : Collections.singletonList(entryName)
            );
            packetApi.getPlayerManager().sendPacketSilently(viewer, packet);
            teams.add(teamName);
            rememberTeam(pair, next);
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Error sending fake nametag team packet.", e);
        }
    }

    private boolean conflictsWithOtherOnlinePlayer(Player target, String entryName) {
        Player entryPlayer = Bukkit.getPlayerExact(entryName);
        return entryPlayer != null && !entryPlayer.getUniqueId().equals(target.getUniqueId());
    }

    private WrapperPlayServerTeams createTeamPacket(String teamName, int mode, ScoreBoardTeamInfo parameters, Collection<String> entries) {
        return new WrapperPlayServerTeams(teamName, TeamMode.values()[mode], parameters, entries);
    }

    private ScoreBoardTeamInfo createTeamParameters(Component prefix, Component suffix, VanillaTeamService.TeamInfo sourceTeam) {
        return new ScoreBoardTeamInfo(sourceTeam.displayName(),
                prefix == null ? Component.empty() : prefix, suffix == null ? Component.empty() : suffix,
                WrapperPlayServerTeams.NameTagVisibility.fromID(VanillaTeamPacketCodec.nameTagVisibility(sourceTeam.nameTagVisibility())),
                WrapperPlayServerTeams.CollisionRule.fromID(VanillaTeamPacketCodec.collisionRule(sourceTeam.collisionRule())),
                VanillaTeamPacketCodec.color(sourceTeam.color()),
                WrapperPlayServerTeams.OptionData.fromValue((byte) VanillaTeamPacketCodec.friendlyFlags(sourceTeam)));
    }

    private void removeTeam(Player player) {
        if (player == null) {
            return;
        }
        String teamName = teamNames.remove(player.getUniqueId());
        if (teamName == null) {
            return;
        }
        forgetTeamForViewers(teamName);
    }

    private void discardUnusedTeamName(Player target) {
        String teamName = teamNames.get(target.getUniqueId());
        if (teamName == null) {
            return;
        }
        for (Set<String> teams : viewerTeams.values()) {
            if (teams.contains(teamName)) {
                return;
            }
        }
        teamNames.remove(target.getUniqueId(), teamName);
    }

    private void removeTeamForViewer(Player viewer, String teamName) {
        if (viewer == null || teamName == null || !viewer.isOnline()) {
            return;
        }
        Set<String> teams = viewerTeams.get(viewer.getUniqueId());
        if (teams == null || !teams.remove(teamName)) {
            return;
        }
        sendTeamRemovePacket(viewer, teamName);
        // Each synthetic team belongs to one target, so only that pair's state is stale.
        for (var entry : teamNames.entrySet()) {
            if (teamName.equals(entry.getValue())) {
                forgetTeam(new ClientPlayerInfo.Pair(entry.getKey(), viewer.getUniqueId()));
            }
        }
        if (teams.isEmpty()) {
            viewerTeams.remove(viewer.getUniqueId(), teams);
        }
    }

    private void forgetTeamForViewers(String teamName) {
        if (teamName == null) {
            return;
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            removeTeamForViewer(viewer, teamName);
        }
    }

    private void sendTeamRemovePacket(Player viewer, String teamName) {
        if (viewer == null || !viewer.isOnline() || teamName == null) {
            return;
        }
        try {
            WrapperPlayServerTeams packet = createTeamPacket(teamName, 1, null, Collections.emptyList());
            packetApi.getPlayerManager().sendPacketSilently(viewer, packet);
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Error removing fake nametag team packet.", e);
        }
    }

    private String createTeamName(UUID uuid) {
        String raw = uuid.toString().replace("-", "");
        return "sm" + raw.substring(0, 13);
    }

}
