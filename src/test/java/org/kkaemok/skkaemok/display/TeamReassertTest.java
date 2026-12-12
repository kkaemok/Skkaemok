package org.kkaemok.skkaemok.display;

import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/**
 * Another plugin's team packet, such as TAB's after /tab reload, moves an entry out of
 * Skkaemok's synthetic team on that client. The entry is put back once, on the next tick.
 * Each client is modelled the way the vanilla client applies team packets: an entry is in at
 * most one team, and joining a team leaves the previous one. This is a packet simulation.
 */
class TeamReassertTest {
    /** One client's teams. */
    private static final class Client {
        final Map<String, NameTagVisibility> teams = new HashMap<>();
        final Map<String, String> entryTeam = new HashMap<>();

        void apply(String team, TeamMode mode, NameTagVisibility visibility, Collection<String> players) {
            switch (mode) {
                case CREATE -> {
                    teams.put(team, visibility);
                    players.forEach(player -> entryTeam.put(player, team));
                }
                case REMOVE -> {
                    teams.remove(team);
                    entryTeam.values().removeIf(team::equals);
                }
                case UPDATE -> teams.put(team, visibility);
                case ADD_ENTITIES -> players.forEach(player -> entryTeam.put(player, team));
                case REMOVE_ENTITIES -> players.forEach(player -> entryTeam.remove(player, team));
            }
        }

        boolean tagVisible(String entry) {
            String team = entryTeam.get(entry);
            return team == null || teams.get(team) != NameTagVisibility.NEVER;
        }
    }

    private final Map<UUID, Client> clients = new HashMap<>();

    private Client client(Player viewer) {
        return clients.computeIfAbsent(viewer.getUniqueId(), ignored -> new Client());
    }

    /** Skkaemok's packets reach the client in order and skip the PacketEvents listeners. */
    private void connect(NametagHarness harness) {
        harness.wire = sent -> {
            if (!(sent.packet() instanceof WrapperPlayServerTeams packet)) return;
            NameTagVisibility visibility = packet.getTeamInfo().map(WrapperPlayServerTeams.ScoreBoardTeamInfo::getTagVisibility).orElse(null);
            client(sent.viewer()).apply(packet.getTeamName(), packet.getTeamMode(), visibility, packet.getPlayers());
        };
    }

    /** A team packet from another plugin: the listener sees it, then the client applies it. */
    private void foreign(NametagHarness harness, Player viewer, String team, TeamMode mode, String... players) {
        harness.manager.observeTeamPacket(viewer.getUniqueId(), team, mode, List.of(players));
        client(viewer).apply(team, mode, NameTagVisibility.ALWAYS, List.of(players));
    }

    /** TAB's reload: its teams are removed and created again, with each player as the entry. */
    private void tabReload(NametagHarness harness, Player... players) {
        for (Player viewer : harness.online) {
            for (Player target : players) foreign(harness, viewer, "tab_" + target.getName(), TeamMode.REMOVE);
            for (Player target : players) foreign(harness, viewer, "tab_" + target.getName(), TeamMode.CREATE, target.getName());
        }
    }

    private static long teamPackets(NametagHarness harness) {
        return harness.sent.stream().filter(sent -> sent.packet() instanceof WrapperPlayServerTeams).count();
    }

    @Test
    void aHiddenTagStaysHiddenAfterTabReloads() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            harness.capture = true;
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            tabReload(harness, steve, reviewer);
            harness.manager.setNametagHidden(steve, reviewer, true);
            assertFalse(client(reviewer).tagVisible("Steve"));

            tabReload(harness, steve, reviewer);
            assertTrue(client(reviewer).tagVisible("Steve"), "TAB's team took the entry");
            assertEquals(1, harness.scheduled.size(), "one task for the whole reload");
            harness.resetCounters();
            harness.runScheduled();

            assertFalse(client(reviewer).tagVisible("Steve"));
            assertTrue(harness.manager.isNametagHidden(steve, reviewer));
            assertEquals(1, teamPackets(harness), "one membership packet, nothing else");
            WrapperPlayServerTeams packet = (WrapperPlayServerTeams) harness.sent.getFirst().packet();
            assertEquals(TeamMode.ADD_ENTITIES, packet.getTeamMode());
            assertEquals(List.of("Steve"), List.copyOf(packet.getPlayers()));
            assertSame(reviewer, harness.sent.getFirst().viewer());
            assertTrue(client(steve).tagVisible("Reviewer"));
        }
    }

    @Test
    void onlyTheViewersThatHideTheTagGetItBack() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            harness.capture = true;
            Player steve = harness.join("Steve"), alex = harness.join("Alex"), bob = harness.join("Bob");
            harness.manager.setNametagHidden(steve, alex, true);
            harness.manager.setNametagHidden(bob, alex, true);
            harness.manager.setNametagHidden(alex, bob, true);

            tabReload(harness, steve, alex, bob);
            harness.resetCounters();
            harness.runScheduled();

            assertFalse(client(alex).tagVisible("Steve"));
            assertFalse(client(alex).tagVisible("Bob"));
            assertFalse(client(bob).tagVisible("Alex"));
            assertTrue(client(bob).tagVisible("Steve"));
            assertTrue(client(steve).tagVisible("Alex"));
            assertTrue(client(steve).tagVisible("Bob"));
            assertEquals(3, teamPackets(harness));
        }
    }

    @Test
    void repeatedReloadsPutTheEntryBackEachTimeWithoutALoop() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            harness.capture = true;
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.manager.setNametagHidden(steve, reviewer, true);
            for (int round = 0; round < 5; round++) {
                tabReload(harness, steve, reviewer);
                harness.resetCounters();
                harness.runScheduled();
                assertFalse(client(reviewer).tagVisible("Steve"), "round " + round);
                assertEquals(1, teamPackets(harness), "round " + round);
                assertTrue(harness.scheduled.isEmpty(), "putting it back schedules nothing more");
            }
        }
    }

    @Test
    void aShownTagIsLeftToTheOtherTeam() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.manager.setNametagHidden(steve, reviewer, true);
            harness.manager.setNametagHidden(steve, reviewer, false);
            tabReload(harness, steve, reviewer);
            assertTrue(harness.scheduled.isEmpty());
            assertTrue(client(reviewer).tagVisible("Steve"));
            assertEquals("tab_Steve", client(reviewer).entryTeam.get("Steve"));
        }
    }

    @Test
    void packetsThatMoveNoManagedEntryScheduleNothing() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.manager.setNametagHidden(steve, reviewer, true);
            foreign(harness, reviewer, "tab_Reviewer", TeamMode.CREATE, "Reviewer");
            foreign(harness, reviewer, "tab_Steve", TeamMode.UPDATE);
            foreign(harness, reviewer, "tab_Steve", TeamMode.REMOVE);
            foreign(harness, reviewer, "tab_Steve", TeamMode.REMOVE_ENTITIES, "Steve");
            foreign(harness, steve, "tab_Steve", TeamMode.CREATE, "Steve");
            assertTrue(harness.scheduled.isEmpty());
            assertFalse(client(reviewer).tagVisible("Steve"));
        }
    }

    @Test
    void aNicknamedEntryIsNotTheAccountNameTabUses() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.names.store(steve.getUniqueId(), null, "Knight");
            harness.manager.updateForAllViewers(steve);
            harness.manager.setNametagHidden(steve, reviewer, true);
            assertFalse(client(reviewer).tagVisible("Knight"));
            tabReload(harness, steve, reviewer);
            assertTrue(harness.scheduled.isEmpty(), "TAB never names the nickname entry");
            assertFalse(client(reviewer).tagVisible("Knight"));

            foreign(harness, reviewer, "other", TeamMode.ADD_ENTITIES, "Knight");
            harness.runScheduled();
            assertFalse(client(reviewer).tagVisible("Knight"), "another plugin moving the nickname entry");
        }
    }

    @Test
    void aViewerWhoLeftBeforeTheNextTickGetsNothing() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            harness.capture = true;
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.manager.setNametagHidden(steve, reviewer, true);
            tabReload(harness, steve, reviewer);
            harness.manager.removePlayer(reviewer);
            harness.resetCounters();
            harness.runScheduled();
            assertEquals(0, teamPackets(harness));
        }
    }

    @Test
    void nothingIsScheduledWhileThePluginIsDisabled() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.manager.setNametagHidden(steve, reviewer, true);
            when(harness.plugin.isEnabled()).thenReturn(false);
            tabReload(harness, steve, reviewer);
            assertTrue(harness.scheduled.isEmpty());
        }
    }

    @Test
    void aRealTeamJoinOnTheServerDoesNotUndoTheHiddenTag() {
        try (NametagHarness harness = new NametagHarness()) {
            connect(harness);
            Player steve = harness.join("Steve"), reviewer = harness.join("Reviewer");
            harness.manager.setNametagHidden(steve, reviewer, true);
            // The server's own scoreboard sends a join of the real team to every client.
            foreign(harness, reviewer, "red", TeamMode.ADD_ENTITIES, "Steve");
            harness.runScheduled();
            assertFalse(client(reviewer).tagVisible("Steve"));
        }
    }
}
