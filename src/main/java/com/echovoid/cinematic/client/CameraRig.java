package com.echovoid.cinematic.client;

import com.echovoid.cinematic.core.eval.CameraPose;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;

/**
 * Клиентская «тележка» камеры. Не добавляется в мир и не видна серверу.
 * Позиция задаётся на каждый кадр (а не тик), поэтому движение гладкое при любом FPS.
 */
public final class CameraRig extends Entity {
    /** Высота глаз как у игрока: ванильная камера сглаживает её смену, и при равных значениях кадр не «плывёт». */
    private static final float EYE = 1.62F;
    private static CameraRig rig;
    private static CameraType previousType;
    static float yaw, pitch, roll;
    static double fov = 70;
    public static double x, y, z;

    private CameraRig(Level level) {
        super(EntityType.MARKER, level);
        noPhysics = true;
        refreshDimensions();
    }

    @Override public EntityDimensions getDimensions(Pose pose) { return EntityDimensions.fixed(0.1F, 0.1F).withEyeHeight(EYE); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }

    public static boolean active() { return rig != null; }

    /** p — в мировых координатах. */
    static void apply(CameraPose p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (rig == null) {
            previousType = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        if (rig == null || rig.level() != mc.level) rig = new CameraRig(mc.level);
        if (mc.getCameraEntity() != rig) mc.setCameraEntity(rig); // после смены измерения игра возвращает камеру игроку
        x = p.pos().x();
        y = p.pos().y();
        z = p.pos().z();
        yaw = p.yaw();
        pitch = p.pitch();
        roll = p.roll();
        fov = p.fov();
        rig.setYRot(yaw);
        rig.setXRot(pitch);
        rig.setPos(x, y - EYE, z);
        rig.setOldPosAndRot();
    }

    static void release() {
        if (rig == null) return;
        rig = null;
        Minecraft mc = Minecraft.getInstance();
        if (previousType != null) mc.options.setCameraType(previousType);
        if (mc.player != null) mc.setCameraEntity(mc.player);
    }
}
