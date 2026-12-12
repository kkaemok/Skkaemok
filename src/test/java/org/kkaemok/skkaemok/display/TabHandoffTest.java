package org.kkaemok.skkaemok.display;

import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Switching tab.manage-names hands the tab-list names between Skkaemok and TAB. This models
 * each viewer's connection as Netty does: packets written from the server thread wait in one
 * queue, in order, and the PacketEvents listener sees a packet only when the queue runs it.
 * TAB writes its packets on the calling thread, as TAB 6.2.1's setName does. This is a packet
 * simulation, not a live client.
 */
class TabHandoffTest {
    private final TabAPI tab = TabAPI.getInstance();

    @BeforeEach
    void resetTab() {
        tab.reset();
    }

    @AfterEach
    void cleanUp() {
        tab.reset();
    }

    /** One event loop for every viewer's channel, and what each client shows in its tab list. */
    private static final class Connections {
        final Deque<Runnable> queue = new ArrayDeque<>();
        final Map<ClientPlayerInfo.Pair, String> shown = new HashMap<>();
        boolean running;

        /** A channel write: immediate on the event loop, otherwise queued behind earlier ones. */
        void write(Runnable delivery) {
            if (running) delivery.run();
            else queue.add(delivery);
        }

        void drain() {
            running = true;
            try {
                while (!queue.isEmpty()) queue.poll().run();
            } finally {
                running = false;
            }
        }

        String shown(Player target, Player viewer) {
            return shown.get(new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()));
        }
    }

    private static String plain(Component component) {
        return component == null ? null : PlainTextComponentSerializer.plainText().serialize(component);
    }

    private NametagHarness harness;
    private Connections connections;

    /** A server with TAB; {@code ordered} false runs the restore as soon as it is asked for. */
    private NametagHarness start(boolean ordered) {
        harness = new NametagHarness(true);
        harness.config.set("tab.custom-name-format", "API-%nickname%");
        harness.config.set("output.tablist", "DIRECT-%nickname%");
        connections = new Connections();
        ClientPlayerInfo info = harness.clientInfo();
        info.viewerQueue(ordered ? (viewer, task) -> connections.queue.add(task) : (viewer, task) -> task.run());
        // Skkaemok's own packets skip the listener but still wait in the channel's queue.
        harness.wire = sent -> {
            if (!(sent.packet() instanceof WrapperPlayServerPlayerInfoUpdate update)) return;
            List<PlayerInfo> entries = List.copyOf(update.getEntries());
            boolean display = update.getActions().contains(Action.UPDATE_DISPLAY_NAME);
            connections.write(() -> {
                if (!display) return;
                for (PlayerInfo entry : entries) connections.shown.put(
                        new ClientPlayerInfo.Pair(entry.getProfileId(), sent.viewer().getUniqueId()),
                        plain(entry.getDisplayName()));
            });
        };
        // TAB formats a player for every viewer right away; its packets go through the listener.
        tab.formatManager.formatted = (target, custom) -> {
            for (Player viewer : harness.online) tabSends(target, viewer, custom);
        };
        return harness;
    }

    private void tabSends(UUID target, Player viewer, String custom) {
        Player player = harness.online.stream().filter(p -> p.getUniqueId().equals(target)).findFirst().orElseThrow();
        String value = custom != null ? custom : "TAB-" + player.getName();
        connections.write(() -> {
            PlayerInfo entry = new PlayerInfo(target);
            entry.setDisplayName(Component.text(value));
            ClientPlayerInfo.Rewritten rewritten = harness.clientInfo()
                    .observe(viewer.getUniqueId(), EnumSet.of(Action.UPDATE_DISPLAY_NAME), List.of(entry));
            PlayerInfo delivered = rewritten == null ? entry : rewritten.entries().get(0);
            connections.shown.put(new ClientPlayerInfo.Pair(target, viewer.getUniqueId()),
                    plain(delivered.getDisplayName()));
        });
    }

    private Player join(String name) {
        Player player = harness.join(name);
        tab.players.put(player.getUniqueId(), TabPlayer.of(player.getUniqueId()));
        return player;
    }

    /** What every client already shows: TAB's own format for everyone. */
    private void tabFormatsEveryone() {
        for (Player target : harness.online) for (Player viewer : harness.online) tabSends(target.getUniqueId(), viewer, null);
        connections.drain();
    }

    /** /skkaemok reload after a configuration change: every player with Skkaemok state is updated. */
    private void reloadWithManageNames(boolean manage) {
        harness.config.set("tab.manage-names", manage);
        for (Player player : List.copyOf(harness.online)) harness.manager.updateForAllViewers(player);
        connections.drain();
    }

    @AfterEach
    void closeHarness() {
        if (harness != null) harness.close();
    }

    @Test
    void turningManageNamesOffShowsTabsFreshNameToEveryViewer() {
        start(true);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        tabFormatsEveryone();
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("API-Lobby", connections.shown(steve, steve));
        assertEquals("DIRECT-Ruby", connections.shown(steve, reviewer));

        reloadWithManageNames(false);

        assertNull(tab.formatManager.names.get(steve.getUniqueId()), "TAB's custom name is released");
        assertEquals("TAB-Steve", connections.shown(steve, steve));
        assertEquals("TAB-Steve", connections.shown(steve, reviewer), "no stale API-Lobby");
    }

    /**
     * The reviewer's failure: reading the last value TAB sent as soon as the override goes,
     * before TAB's queued reset has been seen, puts the old custom name back on the client.
     */
    @Test
    void readingTheLastSentNameBeforeQueuedPacketsReplaysTheStaleName() {
        start(false);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        tabFormatsEveryone();
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();

        reloadWithManageNames(false);

        assertEquals("API-Lobby", connections.shown(steve, reviewer));
    }

    @Test
    void turningManageNamesBackOnGivesTabTheNameAndKeepsOverrides() {
        start(true);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        Player alex = join("Alex");
        tabFormatsEveryone();
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.config.set("tab.manage-names", false);
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        for (Player viewer : harness.online) assertEquals("TAB-Steve", connections.shown(steve, viewer));

        reloadWithManageNames(true);

        assertEquals("API-Lobby", connections.shown(steve, steve));
        assertEquals("API-Lobby", connections.shown(steve, alex));
        assertEquals("DIRECT-Ruby", connections.shown(steve, reviewer));
    }

    @Test
    void repeatedTogglesAlwaysEndOnTheCurrentOwnersName() {
        start(true);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        Player alex = join("Alex");
        tabFormatsEveryone();
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.tabs.store(alex.getUniqueId(), steve.getUniqueId(), "Mint");
        harness.manager.updateForAllViewers(steve);
        harness.manager.updateForAllViewers(alex);
        connections.drain();

        for (int round = 0; round < 4; round++) {
            reloadWithManageNames(false);
            for (Player viewer : harness.online) {
                assertEquals("TAB-Steve", connections.shown(steve, viewer), "round " + round);
                assertEquals("TAB-Alex", connections.shown(alex, viewer), "round " + round);
            }
            reloadWithManageNames(true);
            assertEquals("API-Lobby", connections.shown(steve, steve), "round " + round);
            assertEquals("API-Lobby", connections.shown(steve, alex), "round " + round);
            assertEquals("DIRECT-Ruby", connections.shown(steve, reviewer), "round " + round);
            assertEquals("DIRECT-Mint", connections.shown(alex, steve), "round " + round);
            assertEquals("TAB-Alex", connections.shown(alex, reviewer), "round " + round);
        }
    }

    @Test
    void namesChangedWhileManageNamesIsOffShowOnlyOnceItIsBackOn() {
        start(true);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        tabFormatsEveryone();
        harness.config.set("tab.manage-names", false);
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals(0, tab.formatManager.setCalls, "TAB is left alone");
        assertEquals("TAB-Steve", connections.shown(steve, reviewer));

        harness.tabs.store(steve.getUniqueId(), null, "Hub");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("TAB-Steve", connections.shown(steve, steve));

        reloadWithManageNames(true);
        assertEquals("API-Hub", connections.shown(steve, steve));
        assertEquals("DIRECT-Ruby", connections.shown(steve, reviewer));
    }

    /** A server without TAB; each client's tab-list entry as its packets set it. */
    private NametagHarness startWithoutTab() {
        harness = new NametagHarness();
        harness.config.set("output.tablist", "DIRECT-%nickname%");
        connections = new Connections();
        harness.clientInfo().viewerQueue((viewer, task) -> connections.queue.add(task));
        harness.wire = sent -> {
            if (!(sent.packet() instanceof WrapperPlayServerPlayerInfoUpdate update)) return;
            if (!update.getActions().contains(Action.UPDATE_DISPLAY_NAME)) return;
            List<PlayerInfo> entries = List.copyOf(update.getEntries());
            connections.write(() -> {
                for (PlayerInfo entry : entries) connections.shown.put(
                        new ClientPlayerInfo.Pair(entry.getProfileId(), sent.viewer().getUniqueId()),
                        plain(entry.getDisplayName()));
            });
        };
        return harness;
    }

    /** The server adds the player to the viewer's tab list, as Paper does on join. */
    private void serverAdds(Player target, Player viewer, Component listName) {
        connections.write(() -> {
            PlayerInfo entry = new PlayerInfo(target.getUniqueId());
            entry.setDisplayName(listName);
            ClientPlayerInfo.Rewritten rewritten = harness.clientInfo().observe(viewer.getUniqueId(),
                    EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_DISPLAY_NAME), List.of(entry));
            PlayerInfo delivered = rewritten == null ? entry : rewritten.entries().get(0);
            connections.shown.put(new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()),
                    plain(delivered.getDisplayName()));
        });
    }

    /**
     * Without a custom player-list name the server sends no tab-list name, and the client shows
     * the player's name with their team's prefix and suffix. Giving the name back must clear it
     * again: the plain name would hide that prefix, such as a LuckPerms prefix.
     */
    @Test
    void withoutTabTheOverrideGivesBackTheServersName() {
        startWithoutTab();
        Player steve = harness.join("Steve");
        Player reviewer = harness.join("Reviewer");
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("DIRECT-Ruby", connections.shown(steve, reviewer));

        harness.config.set("tab.manage-names", false);
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        ClientPlayerInfo.Pair pair = new ClientPlayerInfo.Pair(steve.getUniqueId(), reviewer.getUniqueId());
        assertTrue(connections.shown.containsKey(pair));
        assertNull(connections.shown(steve, reviewer), "no tab-list name, as the server sends");
    }

    @Test
    void resettingAGlobalNameClearsItWhenTheServerSentNone() {
        startWithoutTab();
        Player steve = harness.join("Steve");
        Player reviewer = harness.join("Reviewer");
        serverAdds(steve, reviewer, null);
        serverAdds(steve, steve, null);
        connections.drain();
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("DIRECT-Lobby", connections.shown(steve, reviewer));

        harness.tabs.store(steve.getUniqueId(), null, null);
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        for (Player viewer : List.of(steve, reviewer)) {
            assertTrue(connections.shown.containsKey(new ClientPlayerInfo.Pair(steve.getUniqueId(), viewer.getUniqueId())));
            assertNull(connections.shown(steve, viewer), "not the plain name " + viewer.getName());
        }
    }

    @Test
    void resettingGivesBackACustomPlayerListName() {
        startWithoutTab();
        Player steve = harness.join("Steve");
        Player reviewer = harness.join("Reviewer");
        Player alex = harness.join("Alex");
        steve.playerListName(Component.text("Captain Steve"));
        serverAdds(steve, reviewer, Component.text("Captain Steve"));
        connections.drain();
        harness.tabs.store(steve.getUniqueId(), null, "Lobby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("DIRECT-Lobby", connections.shown(steve, reviewer));
        assertEquals("DIRECT-Lobby", connections.shown(steve, alex));

        harness.tabs.store(steve.getUniqueId(), null, null);
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("Captain Steve", connections.shown(steve, reviewer), "the name the server sent");
        assertEquals("Captain Steve", connections.shown(steve, alex), "none seen: the server's list name");
    }

    @Test
    void aRestoreQueuedBeforeANewOverrideNeverWinsOverIt() {
        start(true);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        tabFormatsEveryone();
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();

        // Removed and set again before the connection catches up.
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), null);
        harness.manager.updateForAllViewers(steve);
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Pearl");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        assertEquals("DIRECT-Pearl", connections.shown(steve, reviewer));
    }

    @Test
    void aClosedManagerSendsNothingFromQueuedRestores() {
        start(true);
        Player steve = join("Steve");
        Player reviewer = join("Reviewer");
        tabFormatsEveryone();
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), "Ruby");
        harness.manager.updateForAllViewers(steve);
        connections.drain();
        harness.tabs.store(steve.getUniqueId(), reviewer.getUniqueId(), null);
        harness.manager.updateForAllViewers(steve);
        harness.clientInfo().close();
        connections.drain();
        assertEquals("DIRECT-Ruby", connections.shown(steve, reviewer), "nothing is sent after close");
    }
}
