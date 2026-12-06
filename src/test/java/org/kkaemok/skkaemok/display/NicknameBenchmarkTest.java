package org.kkaemok.skkaemok.display;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.chat.NameRewriteService;
import org.kkaemok.skkaemok.name.NameSnapshots;
import org.kkaemok.skkaemok.storage.ChatNameStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * A timed scenario with 100 simulated players. Results go to build/nickname-benchmark.txt.
 * Timings are reported, not asserted; packet counts are deterministic and asserted.
 */
class NicknameBenchmarkTest {
    private static final int PLAYERS = 100;
    private static final int RUNS = 7;

    @Test
    void hundredPlayers() throws IOException {
        List<String> report = new ArrayList<>();
        try (NametagHarness harness = new NametagHarness()) {
            List<Player> players = new ArrayList<>();
            for (int i = 0; i < PLAYERS; i++) players.add(harness.join("Player" + i));
            ChatNameManager chat = new ChatNameManager(mock(ChatNameStorage.class), harness.viewerNames);
            NameSnapshots snapshots = new NameSnapshots(harness.plugin, harness.names, chat,
                    harness.viewerNames, mock(NameRewriteService.class));
            for (int i = 0; i < PLAYERS; i++) {
                harness.names.store(players.get(i).getUniqueId(), null,
                        i % 3 == 0 ? "&aKnight of the Eclipse " + i : "TheLegendaryPlayerOfEclipse" + i);
            }

            Player changed = players.get(7);
            int[] counter = {0};
            report.add(line("snapshot refresh after one nickname change", time(() ->
                    harness.names.store(changed.getUniqueId(), null, "Renamed " + counter[0]++))));
            report.add(line("50 nickname changes in one batch", time(() -> snapshots.batch(() -> {
                for (int i = 0; i < 50; i++)
                    harness.names.store(players.get(i).getUniqueId(), null, "Batch " + counter[0]++ + " " + i);
            }))));

            harness.resetCounters();
            report.add(line("first full display sync (100 targets x 100 viewers)", once(() -> {
                for (Player target : players) harness.manager.updateForAllViewers(target);
            })));
            report.add("  packets: " + harness.packets() + " " + harness.packets
                    + ", profile refreshes: " + harness.profileRefreshes.get());

            harness.resetCounters();
            report.add(line("repeat full sync with nothing changed", time(() -> {
                for (Player target : players) harness.manager.updateForAllViewers(target);
            })));
            long idlePackets = harness.packets();
            long idleRefreshes = harness.profileRefreshes.get();
            report.add("  packets: " + idlePackets + ", profile refreshes: " + idleRefreshes);

            harness.resetCounters();
            report.add(line("decoration refresh for one target (100 viewers)", time(() ->
                    harness.manager.refreshDecorations(changed))));

            harness.resetCounters();
            String longName = "<gradient:#fe1010:#1550ee>" + "기사 👩‍🚀 Long Nickname ".repeat(20) + "</gradient>";
            String plainLong = "기사 👩‍🚀 Long Nickname é ".repeat(30);
            int[] flip = {0};
            report.add(line("one long nickname change, all viewers", time(() -> {
                harness.names.store(changed.getUniqueId(), null,
                        (flip[0]++ % 2 == 0 ? plainLong : longName) + flip[0]);
                harness.manager.updateForAllViewers(changed);
            })));
            snapshots.close();

            assertEquals(0, idlePackets, "an unchanged resync must not send packets");
            assertEquals(0, idleRefreshes, "an unchanged resync must not refresh profiles");
        }
        Path output = Path.of("build", "nickname-benchmark.txt");
        Files.createDirectories(output.getParent());
        Files.write(output, report);
        report.forEach(System.out::println);
    }

    private static String line(String name, double[] millis) {
        return String.format(Locale.ROOT, "%-55s median %8.2f ms  min %8.2f ms", name, millis[0], millis[1]);
    }

    private static double[] time(Runnable task) {
        return time(RUNS, task);
    }

    private static double[] once(Runnable task) {
        long start = System.nanoTime();
        task.run();
        double millis = (System.nanoTime() - start) / 1e6;
        return new double[] {millis, millis};
    }

    private static double[] time(int runs, Runnable task) {
        task.run(); // warm-up
        double[] samples = new double[runs];
        for (int i = 0; i < runs; i++) {
            long start = System.nanoTime();
            task.run();
            samples[i] = (System.nanoTime() - start) / 1e6;
        }
        Arrays.sort(samples);
        return new double[] {samples[runs / 2], samples[0]};
    }
}
