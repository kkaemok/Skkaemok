package org.kkaemok.skkaemok.display;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.*;

class ThreadConfinementTest {
    @Test
    void allocatorRejectsCallsFromAnotherThread() {
        NicknameNametag names = new NicknameNametag();
        var pair = new ClientPlayerInfo.Pair(UUID.randomUUID(), UUID.randomUUID());
        names.resolve(pair, "Steve", Component.text("Knight"), ignored -> false);
        ExecutionException failure = assertThrows(ExecutionException.class, () ->
                CompletableFuture.runAsync(() ->
                        names.resolve(pair, "Steve", Component.text("Other"), ignored -> false)).get());
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertThrows(ExecutionException.class, () ->
                CompletableFuture.runAsync(() -> names.remove(pair.target())).get());
        assertEquals("Knight", names.profileName(pair));
    }

    @Test
    void offThreadCallersAreReplayedOnTheServerThread() {
        try (NametagHarness harness = new NametagHarness()) {
            Player target = harness.join("Steve");
            Player viewer = harness.join("Alex");
            harness.names.store(target.getUniqueId(), null, "Knight");
            harness.primaryThread.set(false);
            harness.manager.updateForAllViewers(target);
            harness.manager.updateForViewer(target, viewer);
            harness.manager.refreshDecorations(target);
            harness.manager.reserveAccountName(viewer);
            harness.manager.removePlayer(viewer);
            assertEquals(0, harness.packets());
            assertNull(harness.manager.profileName(target, viewer));
            assertEquals(5, harness.scheduled.size());

            harness.primaryThread.set(true);
            harness.scheduled.subList(4, 5).clear(); // keep the viewer online for the check below
            harness.runScheduled();
            assertTrue(harness.packets() > 0);
            assertEquals("Knight", harness.manager.profileName(target, viewer));
        }
    }

    @Test
    void joiningAccountTakesItsNameBackFromAnotherPlayersFragment() {
        try (NametagHarness harness = new NametagHarness()) {
            Player target = harness.join("Alpha");
            Player viewer = harness.join("Viewer");
            harness.names.store(target.getUniqueId(), null, "Bravo");
            harness.manager.updateForAllViewers(target);
            assertEquals("Bravo", harness.manager.profileName(target, viewer));

            Player joining = harness.join("Bravo");
            harness.resetCounters();
            harness.manager.reserveAccountName(joining);
            assertNotEquals("Bravo", harness.manager.profileName(target, viewer));
            assertNotEquals("Bravo", harness.manager.profileName(target, target));
            assertTrue(harness.profileRefreshes.get() > 0 || harness.packets() > 0,
                    "the relocated fragment must be sent before the joining entry");
        }
    }

    @Test
    void profileNameReportsTheViewersFragmentOnlyOnTheServerThread() {
        try (NametagHarness harness = new NametagHarness()) {
            var steve = harness.join("Steve");
            var alex = harness.join("Alex");
            assertEquals("Steve", harness.manager.profileName(steve, alex));
            harness.names.store(steve.getUniqueId(), null, "Knight of the Eclipse and the Dawn");
            harness.manager.updateForAllViewers(steve);
            String profile = harness.manager.profileName(steve, alex);
            assertNotEquals("Steve", profile);
            assertTrue(profile.length() <= 16, profile);
            harness.primaryThread.set(false);
            assertNull(harness.manager.profileName(steve, alex));
        }
    }
}
