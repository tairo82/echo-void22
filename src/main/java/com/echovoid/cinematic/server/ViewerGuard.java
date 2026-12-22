package com.echovoid.cinematic.server;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/**
 * Переносит зрителя к сцене и возвращает обратно. Точка возврата хранится в данных игрока,
 * поэтому выход из игры или падение сервера посреди сцены не оставит его у декораций.
 */
public final class ViewerGuard {
    private static final String KEY = "echocinematic_return";

    private ViewerGuard() {}

    public static void enter(ServerPlayer p, ServerLevel level, Vec3 anchor) {
        if (!p.getPersistentData().contains(KEY)) {
            CompoundTag t = new CompoundTag();
            t.putString("dim", p.level().dimension().location().toString());
            t.putDouble("x", p.getX());
            t.putDouble("y", p.getY());
            t.putDouble("z", p.getZ());
            t.putFloat("yaw", p.getYRot());
            t.putFloat("pitch", p.getXRot());
            t.putBoolean("mayfly", p.getAbilities().mayfly);
            t.putBoolean("flying", p.getAbilities().flying);
            t.putBoolean("gravity", !p.isNoGravity());
            p.getPersistentData().put(KEY, t);
        }
        p.stopRiding();
        if (p.containerMenu != p.inventoryMenu) p.closeContainer(); // без проверки закрылось бы и окно редактора
        // Полёт нужен до телепортации: иначе ванильная защита выгонит неподвижного зрителя за «Flying is not enabled».
        p.getAbilities().mayfly = true;
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.setNoGravity(true);
        p.setDeltaMovement(0, 0, 0);
        p.teleportTo(level, anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot());
    }

    /** Удерживает зрителя в точке: вокруг неё сервер загружает чанки и отправляет актёров. */
    public static void hold(ServerPlayer p, ServerLevel level, Vec3 anchor) {
        if (p.level() != level || p.distanceToSqr(anchor) > 4) p.teleportTo(level, anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot());
    }

    public static void restore(ServerPlayer p) {
        if (!p.getPersistentData().contains(KEY)) return;
        CompoundTag t = p.getPersistentData().getCompound(KEY);
        p.getPersistentData().remove(KEY);
        ResourceLocation dim = ResourceLocation.tryParse(t.getString("dim"));
        ServerLevel level = dim == null ? null : p.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (level == null) level = p.serverLevel();
        p.setNoGravity(!t.getBoolean("gravity"));
        p.fallDistance = 0;
        p.teleportTo(level, t.getDouble("x"), t.getDouble("y"), t.getDouble("z"), t.getFloat("yaw"), t.getFloat("pitch"));
        p.getAbilities().mayfly = t.getBoolean("mayfly");
        p.getAbilities().flying = t.getBoolean("flying");
        p.onUpdateAbilities();
    }

    /** Где игрок стоял до начала показа. */
    public static Vec3 homeOf(ServerPlayer p) {
        if (!p.getPersistentData().contains(KEY)) return p.position();
        CompoundTag t = p.getPersistentData().getCompound(KEY);
        return new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
    }

}
