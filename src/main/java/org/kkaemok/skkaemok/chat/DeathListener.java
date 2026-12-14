package org.kkaemok.skkaemok.chat;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

public final class DeathListener implements Listener {
    private final NameRewriteService nameRewriteService;

    public DeathListener(NameRewriteService nameRewriteService) {
        if (nameRewriteService == null) {
            throw new IllegalArgumentException("NameRewriteService cannot be null");
        }
        this.nameRewriteService = nameRewriteService;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player deadPlayer = event.getEntity();
        Player killer = deadPlayer.getKiller();
        Component message = event.deathMessage();
        if (message == null) {
            return;
        }

        Component next = nameRewriteService.announcement(message, deadPlayer, 0);
        if (killer != null) next = nameRewriteService.announcement(next, killer, 1);
        if (next != message) event.deathMessage(next);
    }
}
