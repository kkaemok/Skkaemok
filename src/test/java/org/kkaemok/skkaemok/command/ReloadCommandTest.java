package org.kkaemok.skkaemok.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.Skkaemok;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** /skkaemok reload tells the operator which data files did not load. */
class ReloadCommandTest {
    private String reload(List<String> failed) {
        Skkaemok plugin = mock(Skkaemok.class);
        when(plugin.reloadAndReport()).thenReturn(failed);
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("skkaemok.op")).thenReturn(true);
        new SkkaemokCommand(plugin).onCommand(sender, mock(Command.class), "skkaemok", new String[] {"reload"});
        verify(plugin).reloadAndReport();
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(message.capture());
        return message.getValue();
    }

    @Test
    void aCleanReloadSaysSo() {
        assertEquals("Skkaemok reloaded.", reload(List.of()));
    }

    @Test
    void failedFilesAreNamed() {
        String message = reload(List.of("nicknames.json", "viewer-names.json"));
        assertTrue(message.contains("2 files could not be loaded: nicknames.json, viewer-names.json"), message);
        assertTrue(message.contains("not saved until they load"), message);
        assertFalse(message.startsWith("Skkaemok reloaded."), message);
    }
}
