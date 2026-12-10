package org.kkaemok.skkaemok.command.nickname;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.UUID;

/**
 * Finds the entity under a player's crosshair the way the client picks it: blocks by their
 * outline, then pickable entities nearer than that block, within the player's interaction ranges.
 * A vanilla client suggests this entity's UUID for arguments that accept any entity.
 */
final class CrosshairTarget {
    private CrosshairTarget() {}

    static String of(Object source) {
        if (!Bukkit.isPrimaryThread()) return null;
        UUID id = NativeBrigadierAdapter.viewer(source);
        Player player = id == null ? null : Bukkit.getPlayer(id);
        return player == null ? null : of(player);
    }

    static String of(Player player) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        double entityRange = range(player, 3.0, "entity_interaction_range", "player.entity_interaction_range");
        double blockRange = range(player, 4.5, "block_interaction_range", "player.block_interaction_range");
        double reach = Math.max(entityRange, blockRange);
        RayTraceResult block = player.getWorld().rayTraceBlocks(eye, direction, reach, FluidCollisionMode.NEVER, false);
        if (block != null) reach = block.getHitPosition().distance(eye.toVector());
        RayTraceResult hit = player.getWorld().rayTraceEntities(eye, direction, reach, 0.0,
                entity -> !entity.equals(player) && pickable(entity));
        if (hit == null || hit.getHitEntity() == null) return null;
        double distance = hit.getHitPosition().distance(eye.toVector());
        return distance < reach && distance <= entityRange ? hit.getHitEntity().getUniqueId().toString() : null;
    }

    private static double range(Player player, double fallback, String... keys) {
        for (String key : keys) {
            try {
                Attribute attribute = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(key));
                AttributeInstance instance = attribute == null ? null : player.getAttribute(attribute);
                if (instance != null) return instance.getValue();
            } catch (RuntimeException | LinkageError ignored) {
                // Attribute names differ between versions; try the next one.
            }
        }
        return fallback;
    }

    private static boolean pickable(Entity entity) {
        if (entity instanceof Player player && player.getGameMode() == GameMode.SPECTATOR) return false;
        try {
            Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
            return (boolean) handle.getClass().getMethod("isPickable").invoke(handle);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return true;
        }
    }
}
