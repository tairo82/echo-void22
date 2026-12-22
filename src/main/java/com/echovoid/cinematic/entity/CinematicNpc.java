package com.echovoid.cinematic.entity;

import com.echovoid.cinematic.core.eval.ActorState;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Искусственный актёр — полноценная сущность.
 * В сцене её состоянием каждый тик управляет сценарий; вне сцены она живёт сама: гуляет, патрулирует, открывает двери, разговаривает.
 */
public final class CinematicNpc extends PathfinderMob {
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(CinematicNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> SLIM = SynchedEntityData.defineId(CinematicNpc.class, EntityDataSerializers.BOOLEAN);
    /** "имя|возраст в тиках|скорость|номер" — одной строкой, чтобы смена анимации пришла клиенту атомарно. */
    private static final EntityDataAccessor<String> ANIMATION = SynchedEntityData.defineId(CinematicNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> EMOTION = SynchedEntityData.defineId(CinematicNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> HURT = SynchedEntityData.defineId(CinematicNpc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAME_COLOR = SynchedEntityData.defineId(CinematicNpc.class, EntityDataSerializers.INT);

    private NpcProfile profile = new NpcProfile();
    /** Кому виден актёр; null — всем. Так приватная кат-сцена не видна посторонним. */
    private Set<UUID> viewers;
    private boolean staged;
    private int animationSeq;
    private double lastAnimStart = Double.NaN;
    private double lastHurt = -1;
    private String mainId = "", offId = "";
    private int nextLine;
    private int gestureCooldown = 200;
    private int gestureTicks;

    // Клиент: разобранная анимация и моменты начала.
    private String clientAnim = "";
    private double clientAnimStart;
    private double clientAnimSpeed = 1;
    private int clientEmotionStart;

    public CinematicNpc(EntityType<? extends CinematicNpc> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation nav) nav.setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(SKIN, "");
        b.define(SLIM, false);
        b.define(ANIMATION, "|0|1|0");
        b.define(EMOTION, "neutral");
        b.define(HURT, 0);
        b.define(NAME_COLOR, 0x22D3EE);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Monster.class, 10F, 1.0, 1.35) {
            @Override public boolean canUse() { return profile.look.personality.courage < 0.35 && super.canUse(); }
        });
        goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        goalSelector.addGoal(3, new PatrolGoal());
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override public boolean canUse() { return profile.behavior.equals("wander") && super.canUse(); }
        });
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8F) {
            @Override public boolean canUse() { return random.nextDouble() < profile.look.personality.sociability && super.canUse(); }
        });
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /** Обход маршрута: точка за точкой, с паузой на каждой. */
    private final class PatrolGoal extends Goal {
        private int index;
        private int pause;
        private int stuck;

        PatrolGoal() { setFlags(EnumSet.of(Goal.Flag.MOVE)); }
        @Override public boolean canUse() { return profile.behavior.equals("patrol") && !profile.route.isEmpty(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void stop() { getNavigation().stop(); }

        @Override public void tick() {
            if (pause > 0) { pause--; return; }
            Vec3d p = profile.route.get(index % profile.route.size());
            if (distanceToSqr(p.x(), p.y(), p.z()) < 1.5 || ++stuck > 400) {
                index = (index + 1) % profile.route.size();
                stuck = 0;
                pause = (int) (60 * (1.2 - profile.look.personality.energy));
            } else if (getNavigation().isDone()) {
                getNavigation().moveTo(p.x(), p.y(), p.z(), 0.8 + 0.5 * profile.look.personality.energy);
            }
        }
    }

    // ---- Настройка ----

    public NpcProfile profile() { return profile; }

    public void applyProfile(NpcProfile p) {
        profile = p;
        applyLook(p.look);
        entityData.set(EMOTION, p.look.emotion);
        setHand(EquipmentSlot.MAINHAND, p.look.mainHand);
        setHand(EquipmentSlot.OFFHAND, p.look.offHand);
    }

    private void applyLook(Actor a) {
        entityData.set(SKIN, a.skin);
        entityData.set(SLIM, a.slim);
        entityData.set(NAME_COLOR, Json.color(a.nameColor, 0x22D3EE));
        setCustomName(Component.literal(a.displayName()).withColor(Json.color(a.nameColor, 0x22D3EE)));
        setCustomNameVisible(a.showName);
        AttributeInstance size = getAttribute(Attributes.SCALE);
        if (size != null) size.setBaseValue(a.scale);
    }

    /** Передаёт сущность под управление сценария. */
    public void stage(Actor role, Set<UUID> visibleTo) {
        staged = true;
        viewers = visibleTo;
        profile.look = role;
        setNoAi(true);
        setNoGravity(true);
        noPhysics = true;
        setSilent(true);
        applyLook(role);
    }

    public boolean isStaged() { return staged; }

    /** Применяет вычисленное состояние. Вызывается сервером каждый тик сцены. */
    public void applyState(ActorState s, double x, double y, double z, double tick) {
        moveTo(x, y, z, s.yaw, s.pitch);
        setYBodyRot(s.yaw);
        setYHeadRot(s.headYaw);
        setDeltaMovement(0, 0, 0);
        fallDistance = 0;
        if (isInvisible() == s.visible) setInvisible(!s.visible);
        if (isSprinting() != s.running) setSprinting(s.running);
        String name = s.animation;
        boolean changed = !name.equals(currentAnimation()) || !name.isEmpty() && s.animStart != lastAnimStart;
        if (changed) {
            lastAnimStart = s.animStart;
            playAnimation(name, tick - s.animStart, s.animSpeed);
        }
        if (!entityData.get(EMOTION).equals(s.emotion)) entityData.set(EMOTION, s.emotion);
        if (!s.mainHand.equals(mainId)) setHand(EquipmentSlot.MAINHAND, s.mainHand);
        if (!s.offHand.equals(offId)) setHand(EquipmentSlot.OFFHAND, s.offHand);
        if (s.hurtAt >= 0 && s.hurtAt != lastHurt) entityData.set(HURT, entityData.get(HURT) + 1);
        lastHurt = s.hurtAt;
    }

    /** После перемотки анимацию нужно отправить заново с новым возрастом. */
    public void invalidateAnimation() { lastAnimStart = Double.NaN; }

    public void playAnimation(String name, double age, double speed) {
        entityData.set(ANIMATION, name + "|" + Math.max(0, age) + "|" + speed + "|" + ++animationSeq);
    }

    private String currentAnimation() {
        String s = entityData.get(ANIMATION);
        return s.substring(0, s.indexOf('|'));
    }

    private void setHand(EquipmentSlot slot, String id) {
        if (slot == EquipmentSlot.MAINHAND) mainId = id; else offId = id;
        ResourceLocation rl = id.isBlank() ? null : ResourceLocation.tryParse(id);
        setItemSlot(slot, rl == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(rl)));
        setDropChance(slot, 0F);
    }

    // ---- Жизнь вне сцены ----

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || staged) return;
        if (gestureTicks > 0 && --gestureTicks == 0) playAnimation("", 0, 1);
        double energy = profile.look.personality.energy;
        if (gestureTicks == 0 && getNavigation().isDone() && --gestureCooldown <= 0) {
            gestureCooldown = (int) (200 + random.nextInt(600) * (1.3 - energy));
            List<String> pool = switch (profile.look.personality.temperament) {
                case "cheerful" -> List.of("wave", "laugh", "cheer");
                case "grim", "aggressive" -> List.of("cross_arms", "shake_head");
                case "mysterious" -> List.of("cast", "bow", "cross_arms");
                default -> List.of("nod", "shrug", "cross_arms");
            };
            gesture(pool.get(random.nextInt(pool.size())), 40);
        }
    }

    private void gesture(String name, int ticks) {
        gestureTicks = ticks;
        playAnimation(name, 0, 0.8 + 0.4 * profile.look.personality.energy);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || staged) return InteractionResult.PASS;
        if (!level().isClientSide && !profile.lines.isEmpty()) {
            String line = profile.lines.get(nextLine++ % profile.lines.size());
            player.displayClientMessage(Component.literal(profile.look.displayName()).withColor(entityData.get(NAME_COLOR))
                .append(Component.literal(": " + line).withColor(0xFFFFFF)), false);
            getNavigation().stop();
            getLookControl().setLookAt(player, 60F, 60F);
            gesture("talk", 60);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** В сцене корпус поворачивает только сценарий; ванильный контроллер сам разворачивал бы NPC вслед за взглядом. */
    @Override protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override public void clientTick() { if (isNoAi()) setYBodyRot(getYRot()); else super.clientTick(); }
        };
    }

    // ---- Защита актёра и мира ----

    @Override public boolean broadcastToPlayer(ServerPlayer player) { return viewers == null || viewers.contains(player.getUUID()); }
    @Override public boolean isInvulnerableTo(DamageSource source) { return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY); }
    @Override public boolean isPushable() { return !staged; }
    @Override protected void doPush(Entity other) { if (!staged) super.doPush(other); }
    @Override public boolean isPickable() { return !staged; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    /** Актёры сцены не попадают в сохранение: после падения сервера в мире не останется «призраков». */
    @Override public boolean shouldBeSaved() { return !staged && super.shouldBeSaved(); }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("CinematicProfile", profile.toJsonString());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!tag.contains("CinematicProfile")) return;
        try {
            applyProfile(NpcProfile.parse(tag.getString("CinematicProfile")));
        } catch (SceneParser.SceneException e) {
            com.echovoid.cinematic.EchoCinematic.LOG.warn("NPC {}: {}", getUUID(), e.getMessage());
        }
    }

    // ---- Клиент ----

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (!level().isClientSide) return;
        if (ANIMATION.equals(key)) {
            String[] p = entityData.get(ANIMATION).split("\\|", -1);
            clientAnim = p[0];
            clientAnimStart = tickCount - Double.parseDouble(p[1]);
            clientAnimSpeed = Double.parseDouble(p[2]);
        } else if (EMOTION.equals(key)) {
            clientEmotionStart = tickCount;
        } else if (HURT.equals(key) && entityData.get(HURT) > 0) {
            hurtDuration = 10;
            hurtTime = 10;
        }
    }

    public String skin() { return entityData.get(SKIN); }
    public boolean slim() { return entityData.get(SLIM); }
    public String emotion() { return entityData.get(EMOTION); }
    public String animation() { return clientAnim; }
    public double animationTime(float partial) { return Math.max(0, tickCount + partial - clientAnimStart) * clientAnimSpeed; }
    public double animationAge(float partial) { return Math.max(0, tickCount + partial - clientAnimStart); }
    public double emotionAge(float partial) { return tickCount + partial - clientEmotionStart; }
}
