package org.kkaemok.skkaemok.display;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.manager.server.ServerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.kkaemok.skkaemok.integration.LuckPermsHook;
import org.kkaemok.skkaemok.integration.TabCustomNameBridge;
import org.kkaemok.skkaemok.integration.TabIntegration;
import org.kkaemok.skkaemok.name.NameChannel;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.name.ViewerNameManager;
import org.kkaemok.skkaemok.skin.SkinManager;
import org.kkaemok.skkaemok.storage.NameStorage;
import org.kkaemok.skkaemok.storage.SkinStorage;
import org.kkaemok.skkaemok.storage.TablistNameStorage;
import org.kkaemok.skkaemok.storage.ViewerNameStorage;
import org.kkaemok.skkaemok.storage.ViewerSkinStorage;
import org.kkaemok.skkaemok.tablist.TablistNameManager;
import org.mockito.MockedStatic;

import java.util.Optional;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.mockito.Mockito.*;

/**
 * A real NametagManager wired to lightweight (stub-only) Bukkit and PacketEvents doubles.
 * Packets and profile refreshes are counted instead of recorded, so it scales to benchmarks.
 */
final class NametagHarness implements AutoCloseable {
    static {
        org.kkaemok.skkaemok.support.PacketTestApi.initialize();
    }

    final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().stubOnly());
    final YamlConfiguration config = new YamlConfiguration();
    final JavaPlugin plugin = mock(JavaPlugin.class, withSettings().stubOnly());
    ViewerNameManager viewerNames;
    NameManager names;
    TablistNameManager tabs;
    SkinManager skins;
    LuckPermsHook luckPerms;
    /** A mock, or the real bridge talking to the TAB API test double. */
    TabCustomNameBridge tabBridge;
    final PluginManager pluginManager = mock(PluginManager.class, withSettings().stubOnly());
    final BukkitScheduler scheduler = mock(BukkitScheduler.class, withSettings().stubOnly());
    final AtomicBoolean primaryThread = new AtomicBoolean(true);
    final List<Runnable> scheduled = new ArrayList<>();
    final Map<String, AtomicLong> packets = new ConcurrentHashMap<>();
    final AtomicLong profileRefreshes = new AtomicLong();
    /** When set, every sent packet is kept with its recipient. */
    volatile boolean capture;
    record Sent(Player viewer, PacketWrapper<?> packet) {}
    final List<Sent> sent = java.util.Collections.synchronizedList(new ArrayList<>());
    /** When set, receives every packet Skkaemok sends, as the viewer's connection would. */
    volatile java.util.function.Consumer<Sent> wire;
    /** The main scoreboard whose teams are mirrored; null means no scoreboard. */
    volatile org.bukkit.scoreboard.Scoreboard mainScoreboard;
    final List<Player> online = new ArrayList<>();
    private final Map<UUID, Player> byId = new HashMap<>();
    private final Map<String, Player> byName = new HashMap<>();
    private final PacketEventsAPI<?> previousApi = PacketEvents.getAPI();
    NametagManager manager;

    NametagHarness() {
        this(false);
    }

    /** With {@code realTabBridge}, TAB's custom names go through the real bridge to the TAB double. */
    NametagHarness(boolean realTabBridge) {
        try {
            if (realTabBridge) {
                org.bukkit.plugin.Plugin tab = mock(org.bukkit.plugin.Plugin.class, withSettings().stubOnly());
                when(tab.isEnabled()).thenReturn(true);
                when(pluginManager.getPlugin("TAB")).thenReturn(tab);
                tabBridge = new TabCustomNameBridge(plugin, new TabIntegration(plugin));
            } else {
                tabBridge = mock(TabCustomNameBridge.class);
            }
            manager = setup();
        } catch (RuntimeException | Error ex) {
            bukkit.close();
            throw ex;
        }
    }

    private NametagManager setup() {
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        ViewerNameStorage viewerStorage = mock(ViewerNameStorage.class);
        Map<NameChannel, Map<UUID, Map<UUID, String>>> empty = new EnumMap<>(NameChannel.class);
        for (NameChannel channel : NameChannel.values()) empty.put(channel, new HashMap<>());
        when(viewerStorage.load()).thenReturn(Optional.of(empty));
        viewerNames = new ViewerNameManager(viewerStorage);
        names = new NameManager(mock(NameStorage.class, withSettings().stubOnly()), viewerNames);
        tabs = new TablistNameManager(mock(TablistNameStorage.class), viewerNames);
        skins = new SkinManager(mock(SkinStorage.class), mock(ViewerSkinStorage.class));

        bukkit.when(Bukkit::isPrimaryThread).thenAnswer(call -> primaryThread.get());
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
        bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(call -> List.copyOf(online));
        bukkit.when(() -> Bukkit.getPlayer(any(UUID.class)))
                .thenAnswer(call -> byId.get(call.getArgument(0, UUID.class)));
        bukkit.when(() -> Bukkit.getPlayerExact(anyString()))
                .thenAnswer(call -> byName.get(call.getArgument(0, String.class).toLowerCase(Locale.ROOT)));
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong()))
                .thenReturn(mock(BukkitTask.class));
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(BukkitTask.class));

        // No prefix or suffix unless a test stubs one.
        luckPerms = mock(LuckPermsHook.class);
        PacketEvents.setAPI(countingApi());
        try {
            return new NametagManager(plugin, new TabIntegration(plugin), luckPerms,
                    tabBridge, names, skins, tabs,
                    new VanillaTeamService(() -> mainScoreboard));
        } finally {
            PacketEvents.setAPI(previousApi);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private PacketEventsAPI<?> countingApi() {
        PacketEventsAPI api = mock(PacketEventsAPI.class, withSettings().stubOnly());
        PlayerManager players = mock(PlayerManager.class, withSettings().stubOnly().defaultAnswer(call -> {
            if (call.getMethod().getName().startsWith("sendPacket")) {
                for (Object argument : call.getArguments()) {
                    if (argument instanceof PacketWrapper<?> wrapper) {
                        packets.computeIfAbsent(wrapper.getClass().getSimpleName(), key -> new AtomicLong())
                                .incrementAndGet();
                        if (capture && call.getArgument(0) instanceof Player viewer)
                            sent.add(new Sent(viewer, wrapper));
                        java.util.function.Consumer<Sent> connection = wire;
                        if (connection != null && call.getArgument(0) instanceof Player viewer)
                            connection.accept(new Sent(viewer, wrapper));
                    }
                }
            }
            return null;
        }));
        ServerManager server = mock(ServerManager.class, withSettings().stubOnly());
        when(server.getVersion()).thenReturn(ServerVersion.V_1_21_8);
        when(api.getPlayerManager()).thenReturn(players);
        when(api.getServerManager()).thenReturn(server);
        when(api.getEventManager()).thenReturn(mock(EventManager.class, withSettings().stubOnly()));
        when(api.getSettings()).thenReturn(new com.github.retrooper.packetevents.settings.PacketEventsSettings());
        if (previousApi != null) {
            var netty = previousApi.getNettyManager();
            when(api.getNettyManager()).thenReturn(netty);
        }
        return api;
    }

    /**
     * Players are plain proxies rather than Mockito mocks: the benchmark makes millions of
     * calls, and a mock's argument matching would dominate the measurement.
     */
    Player join(String name) {
        UUID id = UUID.nameUUIDFromBytes(name.getBytes());
        PlayerProfile profile = proxy(PlayerProfile.class, (method, args) ->
                method.getName().equals("getProperties") ? Set.of() : null);
        // Paper's playerListName() gives the plain name when no custom list name is set.
        net.kyori.adventure.text.Component[] listName = {null};
        Player player = proxy(Player.class, (method, args) -> switch (method.getName()) {
            case "getUniqueId" -> id;
            case "getName" -> name;
            case "isOnline", "isListed", "isVisibleByDefault" -> true;
            case "canSee" -> !hidden.contains(new ClientPlayerInfo.Pair(((Player) args[0]).getUniqueId(), id));
            case "getPlayerProfile" -> profile;
            case "getScoreboard" -> mainScoreboard;
            case "getGameMode" -> GameMode.SURVIVAL;
            case "getTrackedBy" -> Set.of();
            case "playerListName" -> {
                if (args != null && args.length == 1) {
                    listName[0] = (net.kyori.adventure.text.Component) args[0];
                    yield null;
                }
                yield listName[0] == null ? net.kyori.adventure.text.Component.text(name) : listName[0];
            }
            case "hidePlayer" -> {
                profileRefreshes.incrementAndGet();
                yield null;
            }
            default -> null;
        });
        online.add(player);
        byId.put(id, player);
        byName.put(name.toLowerCase(Locale.ROOT), player);
        return player;
    }

    /** Target/viewer pairs for which canSee returns false. */
    final Set<ClientPlayerInfo.Pair> hidden = ConcurrentHashMap.newKeySet();

    @FunctionalInterface
    interface Handler {
        Object handle(java.lang.reflect.Method method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    static <T> T proxy(Class<T> type, Handler handler) {
        Object[] self = new Object[1];
        self[0] = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (instance, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return instance == args[0];
                        case "hashCode": return System.identityHashCode(instance);
                        case "toString": return type.getSimpleName() + "@" + System.identityHashCode(instance);
                        default:
                    }
                    Object result = handler.handle(method, args);
                    if (result != null || !method.getReturnType().isPrimitive()) return result;
                    Class<?> returned = method.getReturnType();
                    if (returned == boolean.class) return false;
                    if (returned == void.class) return null;
                    if (returned == long.class) return 0L;
                    if (returned == double.class) return 0D;
                    if (returned == float.class) return 0F;
                    return 0;
                });
        return (T) self[0];
    }

    ClientPlayerInfo clientInfo() {
        try {
            java.lang.reflect.Field field = NametagManager.class.getDeclaredField("clientPlayerInfo");
            field.setAccessible(true);
            return (ClientPlayerInfo) field.get(manager);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    void runScheduled() {
        List<Runnable> tasks = List.copyOf(scheduled);
        scheduled.clear();
        tasks.forEach(Runnable::run);
    }

    long packets() {
        return packets.values().stream().mapToLong(AtomicLong::get).sum();
    }

    void resetCounters() {
        packets.clear();
        sent.clear();
        profileRefreshes.set(0);
    }

    @Override
    public void close() {
        manager.close();
        bukkit.close();
    }
}
