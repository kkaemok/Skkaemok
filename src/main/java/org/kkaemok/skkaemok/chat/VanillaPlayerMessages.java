package org.kkaemok.skkaemok.chat;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.entity.Player;

import java.util.ArrayList;

/** Changes the text of a vanilla player label, retaining its style and interaction metadata. */
final class VanillaPlayerMessages {
    private VanillaPlayerMessages() {}

    static boolean connection(String key) {
        return key.equals("multiplayer.player.joined") || key.equals("multiplayer.player.joined.renamed")
                || key.equals("multiplayer.player.left");
    }

    static boolean announcement(String key) {
        return key.startsWith("death.") || key.startsWith("chat.type.advancement.");
    }

    static Component replace(TranslatableComponent message, int position, Player player,
                                    String plain, Component ownedDisplay, Component contextualDisplay) {
        if (position >= message.arguments().size() || plain.isBlank()
                || !(message.arguments().get(position).value() instanceof Component label)) return message;
        Component replacement = label.equals(ownedDisplay) ? contextualDisplay : label(label, player, plain);
        if (replacement == null || replacement.equals(label)) return message;
        var arguments = new ArrayList<>(message.arguments());
        arguments.set(position, TranslationArgument.component(replacement));
        return message.arguments(arguments);
    }

    private static Component label(Component value, Player player, String plain) {
        var hover = value.hoverEvent();
        if (hover != null && (!(hover.value() instanceof HoverEvent.ShowEntity entity)
                || !entity.type().equals(Key.key("minecraft:player"))
                || !entity.id().equals(player.getUniqueId()))) return value;
        if (!(value instanceof TextComponent text)) return value;
        if (text.content().equals(player.getName())) return text.content(plain);
        // Vanilla wraps team prefix, player and suffix in an empty text node.
        if (!text.content().isEmpty()) return value;
        var children = new ArrayList<>(text.children());
        for (int i = 0; i < children.size(); i++) {
            Component next = label(children.get(i), player, plain);
            if (next != children.get(i)) {
                children.set(i, next);
                return text.children(children);
            }
        }
        return value;
    }
}
