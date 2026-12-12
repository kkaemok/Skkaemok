package org.kkaemok.skkaemok.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Names players can set parse styling only: no click, hover or insertion. */
class NicknameTagsTest {
    private static DisplayFormatter formatter(String tags) {
        YamlConfiguration config = new YamlConfiguration();
        if (tags != null) config.set("format.nickname-tags", tags);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(config);
        return new DisplayFormatter(plugin);
    }

    private static List<Component> flatten(Component component) {
        List<Component> all = new ArrayList<>();
        all.add(component);
        component.children().forEach(child -> all.addAll(flatten(child)));
        return all;
    }

    private static boolean hasEvents(Component component) {
        return flatten(component).stream().anyMatch(part ->
                part.clickEvent() != null || part.hoverEvent() != null || part.insertion() != null);
    }

    @Test
    void clickHoverAndInsertionAreNotParsedInNicknames() {
        DisplayFormatter formatter = formatter(null);
        Component name = formatter.parseNickname(
                "<click:run_command:'/op Steve'><hover:show_text:'hi'><insert:x>Knight</insert></hover></click>");
        assertFalse(hasEvents(name));
        assertTrue(PlainTextComponentSerializer.plainText().serialize(name).contains("Knight"));
    }

    @Test
    void stylingStillWorksInNicknames() {
        Component name = formatter(null).parseNickname("<gradient:#ff0000:#0000ff>Knight</gradient> <bold><red>X");
        assertEquals("Knight X", PlainTextComponentSerializer.plainText().serialize(name));
        assertTrue(flatten(name).stream().anyMatch(part -> TextColor.color(0xff0000).equals(part.color())));
    }

    @Test
    void allTagsCanBeEnabledForAdminOnlyNames() {
        Component name = formatter("all").parseNickname("<click:run_command:'/spawn'>Knight</click>");
        assertTrue(hasEvents(name));
    }

    @Test
    void adminTemplatesKeepEveryTag() {
        Component output = formatter(null).parseOutput("<hover:show_text:'Server'>Staff</hover>");
        assertTrue(hasEvents(output));
    }
}
