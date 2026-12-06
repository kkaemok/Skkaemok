package org.kkaemok.skkaemok.lifecycle;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.chat.ChatNameService;
import org.kkaemok.skkaemok.display.NametagManager;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.skin.SkinManager;
import org.kkaemok.skkaemok.tablist.TablistNameManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayerSyncListenerTest {
    @Test
    void accountNamesAreReservedBeforeEveryOtherJoinListener() throws Exception {
        var method = PlayerSyncListener.class.getMethod("reserveJoiningName", PlayerJoinEvent.class);
        assertEquals(EventPriority.LOWEST, method.getAnnotation(EventHandler.class).priority());

        NametagManager tags = mock(NametagManager.class);
        var listener = new PlayerSyncListener(mock(NameManager.class), mock(SkinManager.class), tags,
                mock(TablistNameManager.class), mock(ChatNameService.class));
        Player joining = mock(Player.class);
        listener.reserveJoiningName(new PlayerJoinEvent(joining, net.kyori.adventure.text.Component.empty()));
        verify(tags).reserveAccountName(joining);
    }
}
