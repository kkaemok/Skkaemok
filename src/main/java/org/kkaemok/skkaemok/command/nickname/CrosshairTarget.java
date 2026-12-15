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

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Finds the entity under a player's crosshair the way the client picks it: blocks by their
 * outline, then pickable entities nearer than that block, within the player's interaction ranges.
 * A vanilla client suggests this entity's UUID for arguments that accept any entity.
 */
final class CrosshairTarget {
    /** {@code getHandle()} and the handle's {@code isPickable()}, found once per entity class. */
    private static final ClassValue<Method[]> PICKABLE = new ClassValue<>() {
        @Override protected Method[] computeValue(Class<?> type) {
            try {
                Method handle = type.getMethod("getHandle");
                return new Method[] {handle, handle.getReturnType().getMethod("isPickable")};
            } catch (NoSuchMethodException | RuntimeException ex) {
                return null;
            }
        }
    };
    private static volatile Attribute entityRange, blockRange;
    private static volatile boolean attributesResolved;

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
        resolveAttributes();
        double entityRange = range(player, CrosshairTarget.entityRange, 3.0);
        double blockRange = range(player, CrosshairTarget.blockRange, 4.5);
        double reach = Math.max(entityRange, blockRange);
        RayTraceResult block = player.getWorld().rayTraceBlocks(eye, direction, reach, FluidCollisionMode.NEVER, false);
        if (block != null) reach = block.getHitPosition().distance(eye.toVector());
        RayTraceResult hit = player.getWorld().rayTraceEntities(eye, direction, reach, 0.0,
                entity -> selectable(player, entity));
        if (hit == null || hit.getHitEntity() == null) return null;
        double distance = hit.getHitPosition().distance(eye.toVector());
        return distance < reach && distance <= entityRange ? hit.getHitEntity().getUniqueId().toString() : null;
    }

    private static void resolveAttributes() {
        if (attributesResolved) return;
        entityRange = attribute("entity_interaction_range", "player.entity_interaction_range");
        blockRange = attribute("block_interaction_range", "player.block_interaction_range");
        attributesResolved = true;
    }

    /** Attribute names differ between versions; the first one the server knows is used. */
    private static Attribute attribute(String... keys) {
        for (String key : keys) {
            try {
                Attribute attribute = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(key));
                if (attribute != null) return attribute;
            } catch (RuntimeException | LinkageError ignored) {
                // Try the next name.
            }
        }
        return null;
    }

    private static double range(Player player, Attribute attribute, double fallback) {
        AttributeInstance instance = attribute == null ? null : player.getAttribute(attribute);
        return instance == null ? fallback : instance.getValue();
    }

    static boolean selectable(Player viewer, Entity entity) {
        if (entity.equals(viewer) || !viewer.canSee(entity)) return false;
        if (entity instanceof Player player && player.getGameMode() == GameMode.SPECTATOR) return false;
        Method[] methods = PICKABLE.get(entity.getClass());
        if (methods == null) return true;
        try {
            return (boolean) methods[1].invoke(methods[0].invoke(entity));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return true;
        }
    }
}
