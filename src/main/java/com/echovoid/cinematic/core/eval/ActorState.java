package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.Vec3d;

/** Полное состояние NPC в конкретный момент сцены. Координаты — относительно начала сцены. */
public final class ActorState {
    public Vec3d pos = Vec3d.ZERO;
    /** Высота прыжка над опорой: прибавляется после прижатия к земле. */
    public double lift;
    public float yaw;
    public float headYaw;
    public float pitch;
    /** Имя анимации; пусто — обычная поза с ванильной ходьбой. */
    public String animation = "";
    public double animStart;
    public double animSpeed = 1;
    public String emotion = "neutral";
    public String mainHand = "";
    public String offHand = "";
    public boolean visible = true;
    public boolean moving;
    public boolean running;
    public boolean ground;
    /** Начало последнего полученного удара (постановочного) или -1. */
    public double hurtAt = -1;
}
