package com.echovoid.cinematic.client.render;

import com.echovoid.cinematic.core.anim.Animation;
import com.echovoid.cinematic.core.anim.Animation.Bone;
import com.echovoid.cinematic.entity.CinematicNpc;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;

/** Модель игрока, поверх ванильной ходьбы которой накладываются сценарная анимация и эмоция. */
public final class NpcModel extends PlayerModel<CinematicNpc> {
    private static final float RAD = (float) (Math.PI / 180);

    public NpcModel(ModelPart root, boolean slim) { super(root, slim); }

    @Override public void setupAnim(CinematicNpc npc, float limbSwing, float limbAmount, float age, float headYaw, float headPitch) {
        rightArmPose = npc.getItemInHand(InteractionHand.MAIN_HAND).isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        leftArmPose = npc.getItemInHand(InteractionHand.OFF_HAND).isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        crouching = false;
        // Ванильная модель сбрасывает не все углы; без этого добавочные наклоны копились бы из кадра в кадр.
        for (ModelPart p : new ModelPart[] {head, body, rightArm, leftArm, rightLeg, leftLeg}) p.resetPose();
        super.setupAnim(npc, limbSwing, limbAmount, age, headYaw, headPitch);

        float partial = age - npc.tickCount;
        Animation a = Animations.get(npc.animation());
        if (a != null) apply(a, npc.animationTime(partial), Math.min(1, npc.animationAge(partial) / 4));
        Animation e = Animations.get("emotion_" + npc.emotion());
        if (e != null) apply(e, npc.emotionAge(partial), Math.min(1, npc.emotionAge(partial) / 8));

        hat.copyFrom(head);
        jacket.copyFrom(body);
        rightSleeve.copyFrom(rightArm);
        leftSleeve.copyFrom(leftArm);
        rightPants.copyFrom(rightLeg);
        leftPants.copyFrom(leftLeg);
    }

    private void apply(Animation a, double time, double weight) {
        for (Bone b : a.bones()) {
            ModelPart part = switch (b) {
                case HEAD -> head;
                case BODY -> body;
                case RIGHT_ARM -> rightArm;
                case LEFT_ARM -> leftArm;
                case RIGHT_LEG -> rightLeg;
                case LEFT_LEG -> leftLeg;
                case ROOT -> null; // всё тело двигает NpcRenderer
            };
            if (part == null) continue;
            double[] v = a.sample(b, time);
            float w = (float) weight, rx = (float) v[0] * RAD, ry = (float) v[1] * RAD, rz = (float) v[2] * RAD;
            if (a.additive || b == Bone.HEAD) { // голова сохраняет направление взгляда
                part.xRot += rx * w;
                part.yRot += ry * w;
                part.zRot += rz * w;
            } else {
                part.xRot += (rx - part.xRot) * w;
                part.yRot += (ry - part.yRot) * w;
                part.zRot += (rz - part.zRot) * w;
            }
            part.x += (float) v[3] * w;
            part.y -= (float) v[4] * w; // ось Y модели направлена вниз
            part.z += (float) v[5] * w;
            if (b == Bone.BODY) { // ноги остаются соединены с наклонённым корпусом
                float dz = (float) Math.sin(rx * w) * 12, dy = (float) (1 - Math.cos(rx * w)) * 12;
                rightLeg.z += dz;
                leftLeg.z += dz;
                rightLeg.y -= dy;
                leftLeg.y -= dy;
            }
        }
    }
}
