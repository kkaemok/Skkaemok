package org.kkaemok.skkaemok.display;

import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NametagVisibilityTest {
    private static List<WrapperPlayServerTeams> teams(NametagHarness harness, Player viewer) {
        return harness.sent.stream()
                .filter(sent -> sent.viewer() == viewer && sent.packet() instanceof WrapperPlayServerTeams)
                .map(sent -> (WrapperPlayServerTeams) sent.packet())
                .toList();
    }

    private static NameTagVisibility visibility(WrapperPlayServerTeams packet) {
        return packet.getTeamInfo().orElseThrow().getTagVisibility();
    }

    @Test
    void hidingUsesOnlyTheViewersSyntheticTeam() {
        try (NametagHarness harness = new NametagHarness()) {
            harness.capture = true;
            Player steve = harness.join("Steve"), alex = harness.join("Alex"), bob = harness.join("Bob");
            harness.manager.updateForAllViewers(steve);
            harness.resetCounters();

            harness.manager.setNametagHidden(steve, alex, true);
            assertTrue(harness.manager.isNametagHidden(steve, alex));
            assertFalse(harness.manager.isNametagHidden(steve, bob));
            List<WrapperPlayServerTeams> forAlex = teams(harness, alex);
            assertEquals(1, forAlex.size());
            assertEquals(TeamMode.CREATE, forAlex.getFirst().getTeamMode());
            assertEquals(List.of("Steve"), List.copyOf(forAlex.getFirst().getPlayers()));
            assertEquals(NameTagVisibility.NEVER, visibility(forAlex.getFirst()));
            assertEquals(List.of(), teams(harness, bob));
            assertEquals(1, harness.sent.size(), "no PLAYER_INFO change, no other viewer");

            harness.resetCounters();
            harness.manager.setNametagHidden(steve, alex, true);
            harness.manager.updateForAllViewers(steve);
            assertEquals(0, harness.packets(), "repeated hides and resyncs send nothing");

            harness.names.store(steve.getUniqueId(), null, "Knight of the Eclipse");
            harness.manager.updateForAllViewers(steve);
            assertEquals(NameTagVisibility.NEVER, visibility(teams(harness, alex).getLast()));
            assertEquals(NameTagVisibility.ALWAYS, visibility(teams(harness, bob).getLast()));

            harness.resetCounters();
            harness.manager.setNametagHidden(steve, alex, false);
            List<WrapperPlayServerTeams> shown = teams(harness, alex);
            assertEquals(1, shown.size());
            assertEquals(TeamMode.UPDATE, shown.getFirst().getTeamMode(), "the nickname still needs the team");
            assertEquals(NameTagVisibility.ALWAYS, visibility(shown.getFirst()));

            harness.manager.setNametagHidden(steve, alex, true);
            harness.manager.removePlayer(alex);
            assertFalse(harness.manager.isNametagHidden(steve, alex), "session-only state ends on quit");
        }
    }

    @Test
    void showingRestoresTheRealTeamMembership() {
        try (NametagHarness harness = new NametagHarness()) {
            Scoreboard scoreboard = mock(Scoreboard.class);
            Team red = mock(Team.class);
            when(red.getName()).thenReturn("red");
            when(red.displayName()).thenReturn(Component.text("Red"));
            when(red.prefix()).thenReturn(Component.empty());
            when(red.suffix()).thenReturn(Component.empty());
            when(red.getOption(any())).thenReturn(Team.OptionStatus.ALWAYS);
            when(scoreboard.getEntryTeam("Steve")).thenReturn(red);
            harness.mainScoreboard = scoreboard;
            harness.capture = true;
            Player steve = harness.join("Steve"), alex = harness.join("Alex");
            harness.manager.updateForAllViewers(steve);

            harness.manager.setNametagHidden(steve, alex, true);
            assertEquals(NameTagVisibility.NEVER, visibility(teams(harness, alex).getLast()));
            verify(red, never()).setOption(any(), any());

            harness.resetCounters();
            harness.manager.setNametagHidden(steve, alex, false);
            List<WrapperPlayServerTeams> shown = teams(harness, alex);
            assertEquals(2, shown.size());
            assertEquals(TeamMode.REMOVE, shown.get(0).getTeamMode());
            assertEquals(TeamMode.ADD_ENTITIES, shown.get(1).getTeamMode());
            assertEquals("red", shown.get(1).getTeamName());
            assertEquals(List.of("Steve"), List.copyOf(shown.get(1).getPlayers()));
        }
    }

    @Test
    void removingTheLastPrefixRestoresTheRealTeamMembership() {
        try (NametagHarness harness = new NametagHarness()) {
            Scoreboard scoreboard = mock(Scoreboard.class);
            Team red = mock(Team.class);
            when(red.getName()).thenReturn("red");
            when(red.displayName()).thenReturn(Component.text("Red"));
            when(red.prefix()).thenReturn(Component.empty());
            when(red.suffix()).thenReturn(Component.empty());
            when(red.getOption(any())).thenReturn(Team.OptionStatus.ALWAYS);
            when(scoreboard.getEntryTeam("Steve")).thenReturn(red);
            harness.mainScoreboard = scoreboard;
            harness.capture = true;
            Player steve = harness.join("Steve"), alex = harness.join("Alex");
            doReturn("[Admin] ").when(harness.luckPerms).getPrefix(steve.getUniqueId());
            harness.manager.refreshDecorations(steve);
            assertEquals(TeamMode.CREATE, teams(harness, alex).getLast().getTeamMode());

            harness.resetCounters();
            doReturn(null).when(harness.luckPerms).getPrefix(steve.getUniqueId());
            harness.manager.refreshDecorations(steve);
            List<WrapperPlayServerTeams> released = teams(harness, alex);
            assertEquals(2, released.size());
            assertEquals(TeamMode.REMOVE, released.get(0).getTeamMode());
            assertEquals(TeamMode.ADD_ENTITIES, released.get(1).getTeamMode());
            assertEquals("red", released.get(1).getTeamName());
            assertEquals(List.of("Steve"), List.copyOf(released.get(1).getPlayers()));
        }
    }

    @Test
    void playersWithoutARealTeamAreNotAddedToOne() {
        try (NametagHarness harness = new NametagHarness()) {
            harness.mainScoreboard = mock(Scoreboard.class);
            harness.capture = true;
            Player steve = harness.join("Steve"), alex = harness.join("Alex");
            doReturn("[Admin] ").when(harness.luckPerms).getPrefix(steve.getUniqueId());
            harness.manager.refreshDecorations(steve);

            harness.resetCounters();
            doReturn(null).when(harness.luckPerms).getPrefix(steve.getUniqueId());
            harness.manager.refreshDecorations(steve);
            List<WrapperPlayServerTeams> released = teams(harness, alex);
            assertEquals(1, released.size());
            assertEquals(TeamMode.REMOVE, released.getFirst().getTeamMode());
        }
    }
}
