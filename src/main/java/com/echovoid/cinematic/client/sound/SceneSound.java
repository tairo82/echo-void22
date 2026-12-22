package com.echovoid.cinematic.client.sound;

import com.echovoid.cinematic.client.ClientSession;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;

/** Звук клипа: громкость и положение каждый тик следуют за таймлайном. */
final class SceneSound extends AbstractTickableSoundInstance {
    private final ClientSession session;
    private final Clip clip;
    private final boolean spatial;
    private double time;

    SceneSound(ClientSession session, Clip clip, ResourceLocation id, SoundSource source, double time) {
        super(SoundEvent.createVariableRangeEvent(id), source, SoundInstance.createUnseededRandom());
        this.session = session;
        this.clip = clip;
        this.time = time;
        this.spatial = clip.type == ClipType.SOUND && (clip.has("at") || !clip.str("actor").isEmpty()) || clip.type == ClipType.DIALOGUE && !clip.str("actor").isEmpty();
        this.looping = clip.type != ClipType.DIALOGUE && clip.bool("loop");
        this.pitch = clip.type == ClipType.DIALOGUE ? 1 : (float) Math.max(0.5, Math.min(2, clip.num("pitch")));
        // Затухание по расстоянию считаем сами по параметру range; движок отвечает только за панораму.
        this.attenuation = Attenuation.NONE;
        this.relative = !spatial;
        update();
    }

    void time(double t) { time = t; }
    void halt() { stop(); }

    @Override public void tick() { if (!clip.activeAt(time)) stop(); else update(); }
    /** Без этого звук с нарастанием от нуля движок не запустил бы вовсе. */
    @Override public boolean canStartSilent() { return true; }

    private void update() {
        double v = clip.type == ClipType.DIALOGUE ? clip.num("voiceVolume") : clip.num("volume") * clip.envelope(time);
        if (spatial) {
            Vec3d p = SceneAudio.position(session, clip);
            x = p.x();
            y = p.y();
            z = p.z();
            v *= SceneAudio.falloff(clip, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(new Vec3(x, y, z)));
        }
        volume = (float) Math.max(0, Math.min(1, v));
    }
}
