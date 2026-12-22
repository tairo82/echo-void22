package com.echovoid.cinematic.server;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.model.SceneParser.SceneException;
import com.echovoid.cinematic.core.story.Conditions;
import com.echovoid.cinematic.core.story.StoryContext;
import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/** Все идущие показы сервера. Несколько приватных кат-сцен могут идти одновременно и независимо. */
public final class Director {
    private static final Map<Integer, Playback> ACTIVE = new LinkedHashMap<>();
    private static int nextId = 1;

    private Director() {}

    public static Playback start(Scene scene, ServerLevel level, Vec3 at, Collection<ServerPlayer> audience, boolean preview, String record) {
        List<SceneValidator.Issue> issues = SceneValidator.validate(scene);
        if (SceneValidator.hasErrors(issues))
            throw new SceneException(issues.stream().filter(SceneValidator.Issue::error).findFirst().orElseThrow().toString());
        if (audience.isEmpty()) throw new SceneException("Нет зрителей");
        if (!preview && !Conditions.test(scene.conditions, context(level, audience.size()))) throw new SceneException("Условия запуска сцены «" + scene.id + "» не выполнены");
        for (ServerPlayer p : audience) {
            Playback old = of(p);
            if (old != null) leave(old, p);
        }
        return launch(scene, level, Playback.origin(scene, level, at), audience, preview, record);
    }

    public static Playback startProject(Project project, ServerLevel level, Vec3 at, Collection<ServerPlayer> audience, String record) {
        List<String> ids = project.scenes.stream().filter(s -> SceneStore.INSTANCE.scene(s) != null).toList();
        if (ids.isEmpty()) throw new SceneException("В проекте «" + project.id + "» нет существующих сцен");
        Playback p = start(SceneStore.INSTANCE.scene(ids.get(0)), level, at, audience, false, record);
        p.playlist.addAll(ids.subList(1, ids.size()));
        return p;
    }

    private static Playback launch(Scene scene, ServerLevel level, Vec3 origin, Collection<ServerPlayer> audience, boolean preview, String record) {
        Playback p = new Playback(nextId++, scene, level, origin, audience, preview, record);
        ACTIVE.put(p.id, p);
        p.begin();
        return p;
    }

    private static StoryContext context(ServerLevel level, int viewers) {
        return new StoryContext() {
            @Override public String flag(String key) { return StoryFlags.get(key); }
            @Override public int viewerCount() { return viewers; }
            @Override public long dayTime() { return level.getDayTime(); }
            @Override public double random() { return level.random.nextDouble(); }
        };
    }

    public static void tick() {
        for (Playback p : List.copyOf(ACTIVE.values())) {
            try {
                Playback.End end = p.advance();
                if (p.audience().isEmpty()) finish(p, "");
                else if (end != null) finish(p, end.nextScene());
            } catch (RuntimeException e) { // ошибка одной сцены не должна ронять сервер или запирать зрителей
                EchoCinematic.LOG.error("Сцена {} остановлена из-за ошибки", p.scene().id, e);
                ACTIVE.remove(p.id);
                p.end(false);
            }
        }
    }

    private static void finish(Playback p, String nextId) {
        ACTIVE.remove(p.id);
        List<ServerPlayer> audience = p.audience();
        Scene next = nextId.isEmpty() ? null : SceneStore.INSTANCE.scene(nextId);
        if (!nextId.isEmpty() && next == null) EchoCinematic.LOG.warn("Сцена {} ссылается на несуществующую {}", p.scene().id, nextId);
        boolean go = next != null && !audience.isEmpty() && !SceneValidator.hasErrors(SceneValidator.validate(next));
        p.end(go);
        if (!go) return;
        // Следующая сцена разворачивается от исходной точки, а не от поднятого в небо начала предыдущей.
        Vec3 base = p.scene().absolute ? ViewerGuard.homeOf(audience.get(0)) : p.origin.subtract(p.scene().originOffset.x(), p.scene().originOffset.y(), p.scene().originOffset.z());
        Playback q = launch(next, p.level, Playback.origin(next, p.level, base), audience, false, p.record);
        q.playlist.addAll(p.playlist);
    }

    public static Playback of(ServerPlayer p) {
        for (Playback x : ACTIVE.values()) if (x.viewers().contains(p.getUUID())) return x;
        return null;
    }

    /** Зритель без доступа к управлению во время показа. */
    public static boolean locked(ServerPlayer p) {
        Playback x = of(p);
        return x != null && x.scene().lockPlayers;
    }

    public static void stop(Playback p) { if (ACTIVE.remove(p.id) != null) p.end(false); }

    /** Один зритель выходит; для остальных показ продолжается. */
    public static void leave(Playback p, ServerPlayer who) {
        p.removeViewer(who);
        if (p.viewers().isEmpty()) stop(p);
    }

    public static void disconnected(ServerPlayer who) {
        Playback p = of(who);
        if (p == null) return;
        ViewerGuard.restore(who);
        p.dropOffline(who.getUUID());
        if (p.viewers().isEmpty()) stop(p);
    }

    public static int stopAll() {
        List<Playback> all = List.copyOf(ACTIVE.values());
        all.forEach(Director::stop);
        return all.size();
    }

    public static Collection<Playback> active() { return Collections.unmodifiableCollection(ACTIVE.values()); }
}
