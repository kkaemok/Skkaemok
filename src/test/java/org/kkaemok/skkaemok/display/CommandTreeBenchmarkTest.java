package org.kkaemok.skkaemok.display;

import com.github.retrooper.packetevents.protocol.chat.Node;
import com.github.retrooper.packetevents.protocol.chat.Parsers;
import org.bukkit.event.player.PlayerHideEntityEvent;
import org.bukkit.event.player.PlayerShowEntityEvent;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.chat.NameRewriteService;
import org.kkaemok.skkaemok.command.nickname.CommandTreeNeeds;
import org.kkaemok.skkaemok.command.nickname.NicknameCommandTree;
import org.kkaemok.skkaemok.name.NameSnapshots;
import org.kkaemok.skkaemok.storage.ChatNameStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Command-tree bookkeeping with 500 simulated players. Results go to
 * build/command-tree-benchmark.txt. Timings are reported, not asserted; work counts are asserted.
 */
class CommandTreeBenchmarkTest {
    private static final int PLAYERS = 500;
    private static final int RUNS = 5;

    @Test
    void fiveHundredPlayers() throws IOException {
        List<String> report = new ArrayList<>();
        try (NametagHarness harness = new NametagHarness()) {
            List<Player> players = new ArrayList<>();
            for (int i = 0; i < PLAYERS; i++) players.add(harness.join("Player" + i));
            ChatNameManager chat = new ChatNameManager(mock(ChatNameStorage.class), harness.viewerNames);
            NameSnapshots snapshots = new NameSnapshots(harness.plugin, harness.names, chat,
                    harness.viewerNames, mock(NameRewriteService.class));
            snapshots.batch(() -> {
                for (int i = 0; i < PLAYERS; i += 3)
                    harness.names.store(players.get(i).getUniqueId(), null, "Knight of the Eclipse " + i);
            });
            CommandTreeNeeds trees = new CommandTreeNeeds(snapshots::forViewer);
            players.forEach(player -> trees.record(player.getUniqueId()));

            // What the listener did before: on each change, check every online player, each check
            // resolving every identity's preferred name.
            long[] checked = {0};
            Consumer<Set<UUID>> everyone = viewers -> {
                for (Player player : players) {
                    oldNeeds(snapshots.forViewer(player.getUniqueId()));
                    checked[0]++;
                }
            };
            // What it does now: check only the viewers whose index changed.
            Consumer<Set<UUID>> affected = viewers -> {
                trees.changed(viewers);
                checked[0] += viewers.size();
            };
            Player target = players.get(1);
            List<Player> viewers = players.stream().filter(player -> player != target).toList();
            boolean[] hidden = {false};
            java.util.function.IntConsumer vanish = count -> {
                hidden[0] = !hidden[0];
                for (Player viewer : viewers.subList(0, count)) {
                    var pair = new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId());
                    if (hidden[0]) {
                        harness.hidden.add(pair);
                        snapshots.onHide(new PlayerHideEntityEvent(viewer, target));
                    } else {
                        harness.hidden.remove(pair);
                        snapshots.onShow(new PlayerShowEntityEvent(viewer, target));
                    }
                }
            };
            int sample = 25;

            snapshots.addListener(everyone);
            checked[0] = 0;
            double[] before = time(3, () -> vanish.accept(sample));
            long checksBefore = checked[0] / 4 / sample;
            snapshots.removeListener(everyone);
            report.add(line("hide/show event, before (check all, uncached)", scale(before, 1.0 / sample)));
            report.add(line("  projected: vanish 1 player from 499, before", scale(before, (double) viewers.size() / sample)));
            report.add("  needs checks per event: " + checksBefore);

            snapshots.addListener(affected);
            checked[0] = 0;
            double[] after = time(() -> vanish.accept(viewers.size()));
            long checksAfter = checked[0] / (RUNS + 1) / viewers.size();
            snapshots.removeListener(affected);
            report.add(line("vanish 1 player from 499, now (affected viewers, cached)", after));
            report.add("  needs checks per event: " + checksAfter);

            report.add(line("vanish 1 player from 499, no command listener", time(() -> vanish.accept(viewers.size()))));

            UUID viewer = players.get(2).getUniqueId();
            report.add(line("needs of one viewer, before (uncached)", time(1000, () ->
                    oldNeeds(snapshots.forViewer(viewer)))));
            report.add(line("needs of one viewer, now (cached per index)", time(1000, () ->
                    NicknameCommandTree.Needs.of(snapshots.forViewer(viewer)))));

            List<Node> tree = tree(1000);
            NicknameCommandTree transformer = new NicknameCommandTree();
            NicknameCommandTree.Needs needs = trees.sent(viewer);
            report.add(line("tree rewrite, viewer sees no nicknames (" + tree.size() + " nodes)", time(1000, () ->
                    transformer.transform(tree, false, NicknameCommandTree.Needs.NONE))));
            report.add(line("tree rewrite, viewer sees nicknames (" + tree.size() + " nodes)", time(1000, () ->
                    transformer.transform(tree, false, needs))));
            snapshots.close();
            write(report);

            assertEquals(PLAYERS, checksBefore, "before, every hide or show event checked every player");
            assertEquals(1, checksAfter, "now, each hide or show event checks only its viewer");
            assertEquals(new NicknameCommandTree.Needs(true, true, true), needs);
        }
    }

    private static void write(List<String> report) throws IOException {
        Path output = Path.of("build", "command-tree-benchmark.txt");
        Files.createDirectories(output.getParent());
        Files.write(output, report);
        report.forEach(System.out::println);
    }

    /** The needs check as it was: every identity's preferred name resolved on each call. */
    private static NicknameCommandTree.Needs oldNeeds(org.kkaemok.skkaemok.name.NameIndex index) {
        boolean nicknames = false, longNames = false, spacedNames = false;
        for (var identity : index.identities()) {
            if (!identity.visible()) continue;
            String preferred = index.preferred(identity);
            if (preferred.equals(identity.account())) continue;
            nicknames = true;
            longNames |= preferred.length() > 16;
            spacedNames |= preferred.indexOf(' ') >= 0;
        }
        return nicknames ? new NicknameCommandTree.Needs(true, longNames, spacedNames) : NicknameCommandTree.Needs.NONE;
    }

    private static double[] scale(double[] millis, double factor) {
        return new double[] {millis[0] * factor, millis[1] * factor};
    }

    /** {@code commands} commands shaped like /tp: player, coordinates and destination arguments. */
    private static List<Node> tree(int commands) {
        List<Node> nodes = new ArrayList<>();
        nodes.add(null);
        List<Integer> roots = new ArrayList<>();
        for (int i = 0; i < commands; i++) {
            int base = nodes.size();
            roots.add(base);
            nodes.add(new Node((byte) 1, List.of(base + 1, base + 2, base + 3), 0, "command" + i, (Parsers.Parser) null, null, null));
            nodes.add(new Node((byte) 2, List.of(), 0, "targets", Parsers.ENTITY, List.of((byte) 0), null));
            nodes.add(new Node((byte) 2, List.of(), 0, "location", Parsers.VEC3, null, null));
            nodes.add(new Node((byte) 2, List.of(), 0, "destination", Parsers.ENTITY, List.of((byte) 1), null));
        }
        nodes.set(0, new Node((byte) 0, roots, 0, null, (Parsers.Parser) null, null, null));
        return nodes;
    }

    private static String line(String name, double[] millis) {
        return String.format(Locale.ROOT, "%-62s median %9.4f ms  min %9.4f ms", name, millis[0], millis[1]);
    }

    private static double[] time(Runnable task) {
        return time(RUNS, task);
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
