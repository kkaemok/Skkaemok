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

    final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
    final YamlConfiguration config = new YamlConfiguration();
    final JavaPlugin plugin = mock(JavaPlugin.class);
    ViewerNameManager viewerNames;
    NameManager names;
    TablistNameManager tabs;
    SkinManager skins;
    LuckPermsHook luckPerms;
    final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    final AtomicBoolean primaryThread = new AtomicBoolean(true);
    final List<Runnable> scheduled = new ArrayList<>();
    final Map<String, AtomicLong> packets = new ConcurrentHashMap<>();
    final AtomicLong profileRefreshes = new AtomicLong();
    final List<Player> online = new ArrayList<>();
    private final Map<UUID, Player> byId = new HashMap<>();
    private final Map<String, Player> byName = new HashMap<>();
    private final PacketEventsAPI<?> previousApi = PacketEvents.getAPI();
    NametagManager manager;

    NametagHarness() {
        try {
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
        when(viewerStorage.load()).thenReturn(empty);
        viewerNames = new ViewerNameManager(viewerStorage);
        names = new NameManager(mock(NameStorage.class), viewerNames);
        tabs = new TablistNameManager(mock(TablistNameStorage.class), viewerNames);
        skins = new SkinManager(mock(SkinStorage.class), mock(ViewerSkinStorage.class));

        bukkit.when(Bukkit::isPrimaryThread).thenAnswer(call -> primaryThread.get());
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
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

        // LuckPerms is absent from the test runtime, so the real hook stays disabled.
        luckPerms = new LuckPermsHook(plugin);
        PacketEvents.setAPI(countingApi());
        try {
            return new NametagManager(plugin, new TabIntegration(plugin), luckPerms,
                    mock(TabCustomNameBridge.class), names, skins, tabs,
                    new VanillaTeamService(() -> null));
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

    Player join(String name) {
        UUID id = UUID.nameUUIDFromBytes(name.getBytes());
        Player player = mock(Player.class, withSettings().stubOnly());
        PlayerProfile profile = mock(PlayerProfile.class, withSettings().stubOnly());
        when(profile.getProperties()).thenReturn(Set.of());
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn(name);
        when(player.isOnline()).thenReturn(true);
        when(player.canSee(any(Player.class))).thenReturn(true);
        when(player.isListed(any(Player.class))).thenReturn(true);
        when(player.isVisibleByDefault()).thenReturn(true);
        when(player.getPlayerProfile()).thenReturn(profile);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.getTrackedBy()).thenReturn(Set.of());
        when(player.playerListName()).thenReturn(net.kyori.adventure.text.Component.text(name));
        doAnswer(call -> {
            profileRefreshes.incrementAndGet();
            return null;
        }).when(player).hidePlayer(any(), any(Player.class));
        online.add(player);
        byId.put(id, player);
        byName.put(name.toLowerCase(Locale.ROOT), player);
        return player;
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
        profileRefreshes.set(0);
    }

    @Override
    public void close() {
        manager.close();
        bukkit.close();
    }
}
