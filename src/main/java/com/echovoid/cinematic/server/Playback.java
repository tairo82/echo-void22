package com.echovoid.cinematic.server;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.eval.*;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.story.*;
import com.echovoid.cinematic.entity.CinematicNpc;
import com.echovoid.cinematic.net.Network;
import com.google.gson.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Один идущий показ. Сервер ведёт время, актёров и логику; картинку и звук строят клиенты зрителей. */
public final class Playback implements StoryContext {
    public final int id;
    public final ServerLevel level;
    public final Vec3 origin;
    /** Предпросмотр редактора: логика сюжета не меняет флаги и не уводит в другие сцены. */
    public final boolean preview;
    /** Непустая строка — параметры записи для клиента. */
    public final String record;
    private final Set<UUID> viewers = new LinkedHashSet<>();
    private final Map<String, CinematicNpc> actors = new LinkedHashMap<>();
    private Scene scene;
    private ActorSampler sampler;
    private int tick;
    private boolean paused;
    /** Сцены проекта, ожидающие своей очереди. */
    private float normalRate;
    final Deque<String> playlist = new ArrayDeque<>();

    Playback(int id, Scene scene, ServerLevel level, Vec3 origin, Collection<ServerPlayer> audience, boolean preview, String record) {
        this.id = id;
        this.level = level;
        this.preview = preview;
        this.record = record;
        this.origin = origin;
        for (ServerPlayer p : audience) viewers.add(p.getUUID());
        setScene(scene);
    }

    static Vec3 origin(Scene s, ServerLevel level, Vec3 at) {
        if (s.absolute) return Vec3.ZERO;
        double y = Math.min(Math.floor(at.y) + s.originOffset.y(), level.getMaxBuildHeight() - 48);
        return new Vec3(Math.floor(at.x) + 0.5 + s.originOffset.x(), Math.max(y, level.getMinBuildHeight() + 1), Math.floor(at.z) + 0.5 + s.originOffset.z());
    }

    public Scene scene() { return scene; }
    public int time() { return tick; }
    public boolean paused() { return paused; }
    public Set<UUID> viewers() { return Collections.unmodifiableSet(viewers); }
    public Collection<CinematicNpc> actors() { return actors.values(); }

    private List<ServerPlayer> online() {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID u : viewers) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** Точка, где физически стоят зрители: первый NPC или начало сцены. */
    private Vec3 anchor() {
        if (scene.anchor != null) return origin.add(scene.anchor.x(), scene.anchor.y(), scene.anchor.z());
        if (scene.absolute && !scene.actors.isEmpty()) {
            var p = scene.actors.get(0).pos;
            return new Vec3(p.x(), p.y(), p.z());
        }
        return origin;
    }

    void begin() {
        slowDown();
        for (ServerPlayer p : online()) {
            ViewerGuard.enter(p, level, anchor());
            sendScene(p);
        }
        applyActors();
    }

    /** Плавная запись: игра идёт в N раз медленнее, поэтому даже слабый ПК успевает отрисовать каждый кадр видео. */
    private void slowDown() {
        String[] p = record.split("x");
        if (p.length < 5) return;
        var server = level.getServer();
        if (server.getPlayerList().getPlayerCount() > 1) return; // остальным игрокам мир замедлять нельзя
        try {
            float slow = Math.max(1, Math.min(20, Float.parseFloat(p[4])));
            if (slow <= 1) return;
            normalRate = server.tickRateManager().tickrate();
            server.tickRateManager().setTickRate(Math.max(1, 20 / slow));
        } catch (NumberFormatException e) {
            EchoCinematic.LOG.warn("Неверное замедление записи: {}", p[4]);
        }
    }

    private void setScene(Scene s) {
        scene = s;
        sampler = new ActorSampler(s);
        Map<String, CinematicNpc> old = new HashMap<>(actors);
        actors.clear();
        for (Actor a : s.actors) {
            CinematicNpc npc = old.remove(a.id); // тех же актёров не пересоздаём: при правках в редакторе они не мигают
            boolean fresh = npc == null || npc.isRemoved();
            if (fresh) npc = new CinematicNpc(EchoCinematic.NPC.get(), level);
            npc.stage(a, viewers);
            npc.invalidateAnimation();
            apply(npc, a.id);
            if (!fresh || level.addFreshEntity(npc)) actors.put(a.id, npc);
        }
        old.values().forEach(CinematicNpc::discard);
    }

    /** Правка из редактора: сцена заменяется на ходу, время сохраняется. */
    void replace(Scene s) {
        setScene(s);
        tick = Math.min(tick, s.duration);
        online().forEach(this::sendScene);
    }

    private void sendScene(ServerPlayer p) {
        JsonObject o = new JsonObject();
        o.addProperty("session", id);
        JsonArray at = new JsonArray();
        at.add(origin.x);
        at.add(origin.y);
        at.add(origin.z);
        o.add("origin", at);
        o.addProperty("tick", tick);
        o.addProperty("paused", paused);
        o.addProperty("preview", preview);
        o.addProperty("record", record);
        JsonObject ids = new JsonObject();
        actors.forEach((k, v) -> ids.addProperty(k, v.getId()));
        o.add("entities", ids);
        o.add("scene", scene.toJson());
        Network.sendDoc(p, "play", o.toString());
    }

    void setPaused(boolean v) { paused = v; sync(); }

    void seek(int t) {
        tick = Math.max(0, Math.min(scene.duration, t));
        actors.values().forEach(CinematicNpc::invalidateAnimation);
        applyActors();
        sync();
    }

    private void sync() { for (ServerPlayer p : online()) Network.control(p, "sync", id, tick, paused); }

    /** Результат тика: null — продолжаем, иначе показ закончен. */
    record End(String nextScene) {}

    End advance() {
        if (tick % 10 == 0) for (ServerPlayer p : online()) ViewerGuard.hold(p, level, anchor());
        if (paused) return null;
        for (Clip c : scene.clips) {
            if (c.start > tick) break; // клипы отсортированы по времени
            if (c.start != tick || preview) continue;
            if (c.type == ClipType.FLAG) StoryFlags.set(c.str("key"), c.str("value"));
            if (c.type == ClipType.BRANCH && Conditions.test(c.params.get("conditions"), this)) {
                if (!c.str("scene").isEmpty()) return new End(c.str("scene"));
                int to = (int) c.num("jumpTo");
                if (to >= 0 && to != tick) { seek(to); return null; }
            }
        }
        if (tick % 20 == 0) {
            sync();
            // Актёра могли убрать командой /kill или выгрузкой чанка — возвращаем в кадр.
            if (actors.values().stream().anyMatch(CinematicNpc::isRemoved)) replace(scene);
        }
        applyActors();
        if (++tick <= scene.duration) return null;
        if (preview) { // редактор остаётся на последнем кадре
            tick = scene.duration;
            setPaused(true);
            return null;
        }
        for (JsonElement e : scene.next) {
            JsonObject n = e.getAsJsonObject();
            if (Conditions.test(n.get("conditions"), this)) return new End(Json.str(n, "scene", ""));
        }
        return new End(playlist.isEmpty() ? "" : playlist.poll());
    }

    private void applyActors() { actors.forEach((k, npc) -> apply(npc, k)); }

    private void apply(CinematicNpc npc, String actor) {
        ActorState s = sampler.sample(actor, tick);
        double x = origin.x + s.pos.x(), y = origin.y + s.pos.y(), z = origin.z + s.pos.z();
        if (s.ground) y = ground(x, y, z);
        npc.applyState(s, x, y + s.lift, z, tick);
    }

    /** Поверхность под ногами в пределах шага вверх и трёх блоков вниз; если её нет — высота из сценария. */
    private double ground(double x, double y, double z) {
        for (int by = (int) Math.floor(y + 1); by >= (int) Math.floor(y - 3); by--) {
            BlockPos p = BlockPos.containing(x, by, z);
            VoxelShape shape = level.getBlockState(p).getCollisionShape(level, p);
            if (shape.isEmpty()) continue;
            double top = by + shape.max(Direction.Axis.Y);
            if (top <= y + 1.25) return top;
        }
        return y;
    }

    void removeViewer(ServerPlayer p) {
        viewers.remove(p.getUUID());
        Network.control(p, "stop", id, tick, false);
        ViewerGuard.restore(p);
    }

    void dropOffline(UUID u) { viewers.remove(u); }

    /** keepViewers — сразу начнётся следующая сцена, возвращать зрителей не нужно. */
    void end(boolean keepViewers) {
        if (normalRate > 0) level.getServer().tickRateManager().setTickRate(normalRate);
        normalRate = 0;
        for (ServerPlayer p : online()) {
            Network.control(p, "stop", id, tick, keepViewers);
            if (!keepViewers) ViewerGuard.restore(p);
        }
        actors.values().forEach(CinematicNpc::discard);
        actors.clear();
    }

    List<ServerPlayer> audience() { return online(); }

    // ---- Контекст условий ----
    @Override public String flag(String key) { return StoryFlags.get(key); }
    @Override public int viewerCount() { return viewers.size(); }
    @Override public long dayTime() { return level.getDayTime(); }
    @Override public double random() { return level.random.nextDouble(); }
}
