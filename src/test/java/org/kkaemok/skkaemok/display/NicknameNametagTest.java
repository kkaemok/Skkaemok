package org.kkaemok.skkaemok.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NicknameNametagTest {
    private static final UUID VIEWER = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final NicknameNametag names = new NicknameNametag();
    private final ClientPlayerInfo.Pair pair = new ClientPlayerInfo.Pair(TARGET, VIEWER);

    @Test
    void plainNicknamesKeepEveryCharacterAndFitTheWireLimit() {
        for (int length : new int[] {15, 16, 17, 32, 100}) {
            String name = "abcdefghijklmnopqrstuvwxyz".repeat(4).substring(0, length);
            var parts = names.resolve(pair, "Steve", Component.text(name), ignored -> false);
            assertEquals(name, visible(parts));
            assertEquals(Math.min(16, length), parts.profileName().length());
            if (length <= 16) assertEquals(name, parts.profileName());
        }
    }

    @Test
    void splitFollowsGraphemeBoundariesIncludingJoinedEmojiAndCombiningMarks() {
        String name = "한글 이름 abcdef e\u0301👩‍🚀🇰🇷 끝";
        var parts = names.resolve(pair, "Steve", Component.text(name), ignored -> false);
        Set<Integer> boundaries = Pattern.compile("\\X").matcher(name).results()
                .map(java.util.regex.MatchResult::end)
                .collect(java.util.stream.Collectors.toSet());
        assertTrue(boundaries.contains(PLAIN.serialize(parts.prefix()).length() + parts.profileName().length()));
        assertTrue(parts.profileName().length() <= 16);
        assertEquals(name, visible(parts));
    }

    @Test
    void formattedNameKeepsItsAdventureStylesAndStableProfileAcrossDecorationUpdates() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        DisplayFormatter formatter = new DisplayFormatter(plugin);
        String lastProfile = null;
        for (String raw : new String[] {
                "&aKnight", "&#e61234긴 이름", "<#dd4499>Knight</#dd4499>",
                "<gradient:#fe1010:#1550ee>기사 👩‍🚀 Long Nickname</gradient>"}) {
            Component nickname = formatter.parseNickname(raw);
            var parts = names.resolve(pair, "Steve", nickname, ignored -> false);
            assertEquals(nickname, parts.prefix());
            assertEquals(PLAIN.serialize(nickname), visible(parts));
            assertTrue(parts.profileName().matches("(§[0-9a-f]){8}"));
            if (lastProfile != null) assertEquals(lastProfile, parts.profileName());
            lastProfile = parts.profileName();
        }
    }

    @Test
    void duplicateSegmentsAreUniquePerViewerAndYieldToJoiningAccounts() {
        String name = "TheLegendaryPlayerOfEclipse";
        Component nickname = Component.text(name);
        UUID other = UUID.randomUUID();
        var otherPair = new ClientPlayerInfo.Pair(other, VIEWER);
        var first = names.resolve(pair, "Steve", nickname, ignored -> false);
        var second = names.resolve(otherPair, "Alex", nickname, ignored -> false);
        assertNotEquals(first.profileName(), second.profileName());
        assertEquals(name, visible(first));
        assertEquals(name, visible(second));
        var anotherView = new ClientPlayerInfo.Pair(other, UUID.randomUUID());
        assertEquals(first.profileName(), names.resolve(anotherView, "Alex", nickname, ignored -> false).profileName());

        UUID joining = UUID.randomUUID();
        assertEquals(Set.of(pair, anotherView), Set.copyOf(names.conflicts(joining, first.profileName())));
        var relocated = names.resolve(pair, "Steve", nickname, first.profileName()::equalsIgnoreCase);
        assertNotEquals(first.profileName(), relocated.profileName());
        assertNotEquals(second.profileName(), relocated.profileName());
        names.remove(TARGET);
        assertEquals(second, names.resolve(otherPair, "Alex", nickname, ignored -> false));
    }

    @Test
    void formattedTokenCollisionsAreResolvedEvenForEqualUuidHashes() {
        var firstPair = new ClientPlayerInfo.Pair(new UUID(0, 1), VIEWER);
        var secondPair = new ClientPlayerInfo.Pair(new UUID(1, 0), VIEWER);
        Component styled = Component.text("Knight", net.kyori.adventure.text.format.NamedTextColor.BLUE);
        var first = names.resolve(firstPair, "Steve", styled, ignored -> false);
        var second = names.resolve(secondPair, "Alex", styled, ignored -> false);
        assertNotEquals(first.profileName(), second.profileName());
        assertEquals("Knight", visible(first));
        assertEquals("Knight", visible(second));
    }

    @Test
    void overflowDoesNotTakeTheTargetsNativeScoreboardEntry() {
        String account = "abcdefghijklmnop";
        String longName = account + "q";
        var parts = names.resolve(pair, account, Component.text(longName), ignored -> false);
        assertNotEquals(account, parts.profileName());
        assertEquals(longName, visible(parts));
        assertEquals(account, names.resolve(pair, account, Component.text(account), ignored -> false).profileName());
    }

    private static String visible(NicknameNametag.Parts parts) {
        return PLAIN.serialize(parts.prefix()) + parts.profileName().replaceAll("§[0-9a-f]", "")
                + PLAIN.serialize(parts.suffix());
    }
}
