package com.echovoid.cinematic.core;

import static org.junit.Assert.*;

import com.echovoid.cinematic.core.anim.Animation;
import com.echovoid.cinematic.core.eval.*;
import com.echovoid.cinematic.core.math.*;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.net.Chunker;
import com.echovoid.cinematic.core.story.*;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.Test;

public class CoreTest {
    private static final java.nio.file.Path RES = Paths.get("src/main/resources");

    private static Scene scene(String actors, String timeline) {
        return SceneParser.parse("{\"scene\":\"t\",\"duration\":200,\"actors\":[" + actors + "],\"timeline\":[" + timeline + "]}");
    }

    private static void near(Vec3d a, double x, double y, double z) {
        assertTrue("ожидалось " + x + "," + y + "," + z + ", получено " + a, a.distance(new Vec3d(x, y, z)) < 1e-3);
    }

    @Test public void easingHitsEndpointsAndStaysMonotonic() {
        for (Easing e : Easing.values()) {
            assertEquals(0, e.apply(0), 1e-9);
            assertEquals(1, e.apply(1), 1e-9);
            double prev = 0;
            for (int i = 1; i <= 100; i++) {
                double v = e.apply(i / 100.0);
                assertTrue(e + " убывает", v >= prev - 1e-9);
                prev = v;
            }
        }
        // Эталон CSS ease (0.25,0.1,0.25,1.0) при x = 0.5
        assertEquals(0.8024, Easing.CUBIC_BEZIER.apply(0.5), 1e-3);
    }

    @Test public void pathHasConstantSpeedAndPassesThroughPoints() {
        com.echovoid.cinematic.core.math.Path p = new com.echovoid.cinematic.core.math.Path(
            List.of(new Vec3d(0, 0, 0), new Vec3d(1, 0, 0), new Vec3d(10, 0, 5)), true);
        double min = 1e9, max = 0;
        for (int i = 0; i < 100; i++) {
            double d = p.at(i / 100.0).distance(p.at((i + 1) / 100.0));
            min = Math.min(min, d);
            max = Math.max(max, d);
        }
        assertTrue("скорость неровная: " + min + ".." + max, max / min < 1.15);
        near(p.at(1), 10, 0, 5);
    }

    @Test public void shortFormFromSpecificationWorks() {
        Scene s = SceneParser.parse("{\"scene\":\"echo_intro\",\"duration\":300,\"camera\":{\"type\":\"cinematic\",\"points\":[]},"
            + "\"actors\":[],\"dialogues\":[],\"sounds\":[],\"effects\":[]}");
        assertEquals(1, s.clips.size());
        assertEquals("cinematic", s.clips.get(0).str("mode"));
        assertEquals(300, s.clips.get(0).duration);
    }

    @Test public void sequenceParallelDelayAndAfter() {
        Scene s = SceneParser.parse("{\"scene\":\"t\",\"events\":[{\"id\":\"a\",\"type\":\"flash\",\"duration\":10},{\"delay\":5},"
            + "{\"parallel\":[{\"id\":\"b\",\"type\":\"flash\",\"duration\":30},{\"id\":\"c\",\"type\":\"flash\",\"duration\":10}]},"
            + "{\"id\":\"d\",\"type\":\"flash\",\"duration\":1}],\"timeline\":[{\"id\":\"e\",\"type\":\"flash\",\"after\":\"d\",\"delay\":4}]}");
        assertEquals(15, s.clip("b").start);
        assertEquals(15, s.clip("c").start);
        assertEquals(45, s.clip("d").start);
        assertEquals(50, s.clip("e").start);
    }

    @Test public void cyclesAndDuplicatesAreRejected() {
        assertThrows(SceneParser.SceneException.class, () -> scene("", "{\"id\":\"a\",\"type\":\"flash\",\"after\":\"b\"},{\"id\":\"b\",\"type\":\"flash\",\"after\":\"a\"}"));
        assertThrows(SceneParser.SceneException.class, () -> scene("", "{\"id\":\"a\",\"type\":\"flash\"},{\"id\":\"a\",\"type\":\"flash\"}"));
        assertThrows(SceneParser.SceneException.class, () -> SceneParser.parse("{\"scene\":\"../../etc\"}"));
        assertThrows(SceneParser.SceneException.class, () -> SceneParser.parse("{oops"));
    }

    @Test public void realPlayersCannotBeActors() {
        for (String bad : List.of("{\"id\":\"a\",\"kind\":\"player\"}", "{\"id\":\"a\",\"player\":\"Steve\"}", "{\"id\":\"a\",\"uuid\":\"x\"}"))
            assertThrows(SceneParser.SceneException.class, () -> scene(bad, ""));
        assertEquals("player:Steve", scene("{\"id\":\"a\",\"skin\":\"player:Steve\"}", "").actors.get(0).skin); // только внешность
    }

    @Test public void npcWalksTurnsAndSeeksDeterministically() {
        Scene s = scene("{\"id\":\"a\",\"pos\":[0,0,0]}",
            "{\"type\":\"action\",\"start\":0,\"duration\":100,\"actor\":\"a\",\"action\":\"walk\",\"points\":[[0,0,10]]},"
            + "{\"type\":\"action\",\"start\":100,\"duration\":20,\"actor\":\"a\",\"action\":\"jump\",\"height\":2,\"points\":[[4,0,10]]},"
            + "{\"type\":\"action\",\"start\":130,\"duration\":20,\"actor\":\"a\",\"action\":\"sit\",\"hold\":true},"
            + "{\"type\":\"action\",\"start\":180,\"duration\":10,\"actor\":\"a\",\"action\":\"idle\"}");
        ActorSampler a = new ActorSampler(s);
        near(a.sample("a", 50).pos, 0, 0, 5);
        assertTrue(a.sample("a", 50).moving);
        assertEquals(0, a.sample("a", 50).yaw, 1e-3);
        near(a.sample("a", 110).pos, 2, 0, 10);
        assertEquals(2, a.sample("a", 110).lift, 1e-9);
        assertEquals(0, a.sample("a", 125).lift, 0);
        near(a.position("a", 110), 2, 2, 10);
        near(a.sample("a", 125).pos, 4, 0, 10);
        assertEquals("sit", a.sample("a", 170).animation);
        assertEquals("", a.sample("a", 185).animation);
        near(a.sample("a", 50).pos, 0, 0, 5); // перемотка назад
    }

    @Test public void npcsLookAtEachOtherWithoutRecursion() {
        Scene s = scene("{\"id\":\"a\",\"pos\":[0,0,0],\"yaw\":0},{\"id\":\"b\",\"pos\":[3,0,3],\"yaw\":180}",
            "{\"type\":\"action\",\"duration\":100,\"actor\":\"a\",\"action\":\"look\",\"target\":\"b\"},"
            + "{\"type\":\"action\",\"duration\":100,\"actor\":\"b\",\"action\":\"point\",\"target\":\"a\"},"
            + "{\"type\":\"action\",\"start\":100,\"duration\":40,\"actor\":\"a\",\"action\":\"attack\",\"target\":\"b\"}");
        ActorSampler a = new ActorSampler(s);
        assertEquals(-45, a.sample("a", 50).headYaw, 1e-2);
        assertEquals(135, Vec3d.wrap(a.sample("b", 50).yaw), 1e-2);
        assertTrue(a.sample("b", 108).hurtAt > 0);
        assertEquals(-1, a.sample("a", 108).hurtAt, 0);
    }

    @Test public void everyCameraModeFramesItsTarget() {
        for (String mode : List.of("static", "follow", "cinematic", "orbit", "drone", "tracking")) {
            Scene s = scene("{\"id\":\"a\",\"pos\":[5,0,5],\"yaw\":30}", "{\"type\":\"camera\",\"duration\":100,\"mode\":\"" + mode
                + "\",\"target\":\"a\",\"points\":[[0,2,0],[0,3,8],[9,4,9]]}");
            CameraEvaluator cam = new CameraEvaluator(s);
            TargetResolver r = TargetResolver.of(new ActorSampler(s));
            for (int t = 0; t <= 100; t += 10) {
                CameraPose p = cam.sample(t, r);
                Vec3d look = new Vec3d(5, 1.4, 5);
                assertEquals(mode, Vec3d.yawTo(p.pos(), look), p.yaw(), 0.01);
                assertEquals(mode, Vec3d.pitchTo(p.pos(), look), p.pitch(), 0.01);
            }
        }
    }

    @Test public void followCameraStaysBehindAndFirstPersonIsInTheEyes() {
        Scene s = scene("{\"id\":\"a\",\"pos\":[0,0,0],\"yaw\":0}", "{\"type\":\"camera\",\"duration\":50,\"mode\":\"follow\",\"target\":\"a\",\"offset\":[1,2,4]},"
            + "{\"type\":\"camera\",\"start\":50,\"duration\":50,\"mode\":\"first_person\",\"target\":\"a\"}");
        CameraEvaluator cam = new CameraEvaluator(s);
        TargetResolver r = TargetResolver.of(new ActorSampler(s));
        near(cam.sample(10, r).pos(), -1, 2, -4); // взгляд на +Z: сзади = -Z, справа = -X
        near(cam.sample(60, r).pos(), 0, 1.62, 0);
    }

    @Test public void cameraBlendIsContinuousAndZoomWorks() {
        Scene s = scene("", "{\"type\":\"camera\",\"duration\":50,\"mode\":\"static\",\"points\":[[0,0,0]],\"lookAt\":[0,0,9]},"
            + "{\"type\":\"camera\",\"start\":50,\"duration\":50,\"mode\":\"static\",\"points\":[[10,0,0]],\"lookAt\":[10,0,9],\"blend\":20,\"fov\":60,\"fovTo\":30,\"easing\":\"linear\"}");
        CameraEvaluator cam = new CameraEvaluator(s);
        TargetResolver r = TargetResolver.of(new ActorSampler(s));
        double prev = 0;
        for (double t = 49; t < 80; t += 0.5) {
            double x = cam.sample(t, r).pos().x();
            assertTrue("скачок камеры", x - prev < 0.8 && x >= prev - 1e-9);
            prev = x;
        }
        assertEquals(30, cam.sample(100, r).fov(), 0.01);
    }

    @Test public void fadeOutHoldsUntilNextTransition() {
        Scene s = scene("", "{\"type\":\"fade\",\"start\":10,\"duration\":20,\"mode\":\"out\"},{\"type\":\"fade\",\"start\":100,\"duration\":20,\"mode\":\"in\"}");
        EffectSampler e = new EffectSampler(s);
        assertEquals(0, e.sample(5).fade, 0);
        assertEquals(0.5, e.sample(20).fade, 1e-9);
        assertEquals(1, e.sample(80).fade, 0);
        assertEquals(0, e.sample(130).fade, 0);
        assertFalse(e.sample(5).needsShader());
    }

    @Test public void typewriterRevealsText() {
        assertEquals("", EffectSampler.reveal("Привет, мир", "typewriter", 0, 20));
        assertEquals("При", EffectSampler.reveal("Привет, мир", "typewriter", 3, 20));
        assertEquals("Привет,", EffectSampler.reveal("Привет, мир", "words", 9, 20));
        assertEquals("Привет, мир", EffectSampler.reveal("Привет, мир", "instant", 0, 20));
    }

    @Test public void conditions() {
        StoryContext c = new StoryContext() {
            public String flag(String k) { return k.equals("trust") ? "true" : null; }
            public int viewerCount() { return 3; }
            public long dayTime() { return 24000 + 23000; }
            public double random() { return 0.4; }
        };
        assertTrue(Conditions.test(JsonParser.parseString("[{type:flag,key:trust,equals:'true'},{type:viewers,min:2},{type:time,from:22000,to:2000},{type:random,chance:0.5}]"), c));
        assertFalse(Conditions.test(JsonParser.parseString("{type:not,of:{type:any,of:[{type:flag,key:x},{type:flag,key:trust}]}}"), c));
        assertFalse(Conditions.test(JsonParser.parseString("{type:hack}"), c));
        assertNotNull(Conditions.check(JsonParser.parseString("{type:all,of:[{type:hack}]}")));
    }

    @Test public void documentsSurviveNetworkChunks() throws IOException {
        StringBuilder sb = new StringBuilder();
        Random r = new Random(1);
        for (int i = 0; i < 200_000; i++) sb.append((char) ('а' + r.nextInt(32)));
        List<byte[]> parts = Chunker.split(sb.toString());
        assertTrue(parts.size() > 1);
        Chunker.Assembler a = new Chunker.Assembler();
        String out = null;
        for (int i = 0; i < parts.size(); i++) {
            assertTrue(parts.get(i).length <= Chunker.CHUNK);
            out = a.accept(i, parts.size(), parts.get(i));
        }
        assertEquals(sb.toString(), out);
        assertThrows(IOException.class, () -> new Chunker.Assembler().accept(1, 3, new byte[1]));
        List<byte[]> bomb = Chunker.split("0".repeat(Chunker.MAX_BYTES + 10));
        assertThrows(IOException.class, () -> new Chunker.Assembler().accept(0, 1, bomb.get(0)));
    }

    @Test public void sceneRoundTripKeepsEverything() throws IOException {
        for (java.nio.file.Path p : bundled("scenes")) {
            Scene s = SceneParser.parse(Files.readString(p));
            assertEquals(s.toJsonString(), SceneParser.parse(s.toJsonString()).toJsonString());
        }
    }

    @Test public void bundledScenesAreValidAndUseExistingAssets() throws IOException {
        java.nio.file.Path assets = RES.resolve("assets/echocinematic");
        String sounds = Files.readString(assets.resolve("sounds.json"));
        for (java.nio.file.Path p : bundled("scenes")) {
            Scene s = SceneParser.parse(Files.readString(p));
            assertEquals(p.getFileName().toString(), s.id + ".json");
            assertEquals(s.id, List.of(), SceneValidator.validate(s));
            for (var e : s.animations.entrySet()) assertFalse(e.getKey(), Animation.parse(e.getValue().getAsJsonObject()).bones().isEmpty());
            ActorSampler sampler = new ActorSampler(s);
            EffectSampler fx = new EffectSampler(s);
            for (int t = 0; t <= s.duration; t++) {
                fx.sample(t);
                for (Actor a : s.actors) {
                    ActorState st = sampler.sample(a.id, t);
                    if (!st.animation.isEmpty()) assertTrue(s.id + ": нет анимации " + st.animation, s.animations.has(st.animation) || Files.exists(assets.resolve("cinematic_animations/" + st.animation + ".json")));
                }
            }
            for (Actor a : s.actors) if (a.skin.startsWith("echocinematic:")) assertTrue(a.skin, Files.exists(assets.resolve(a.skin.substring(14))));
            for (Clip c : s.clips) if ((c.type == ClipType.SOUND || c.type == ClipType.MUSIC) && c.str("sound").startsWith("echocinematic:"))
                assertTrue(c.str("sound"), sounds.contains('"' + c.str("sound").substring(14) + '"'));
        }
        for (java.nio.file.Path p : bundled("projects"))
            for (String id : Project.parse(Files.readString(p)).scenes) assertTrue(Files.exists(RES.resolve("echocinematic_defaults/scenes/" + id + ".json")));
    }

    @Test public void demoFollowsTheScript() throws IOException {
        Scene s = SceneParser.parse(Files.readString(RES.resolve("echocinematic_defaults/scenes/rift_awakening.json")));
        CameraEvaluator cam = new CameraEvaluator(s);
        TargetResolver r = TargetResolver.of(new ActorSampler(s));
        EffectSampler fx = new EffectSampler(s);
        Vec3d npc = s.actors.get(0).pos;
        assertTrue("2: камера отдаляется", cam.sample(165, r).pos().distance(npc) > cam.sample(5, r).pos().distance(npc) + 8);
        assertTrue("3: туман сгущается", fx.sample(100).fog < fx.sample(190).fog);
        assertTrue("6: искажается только небо", fx.sample(380).distort > 0.5 && fx.sample(380).distortSkyOnly);
        assertTrue("7: разлом", fx.sample(460).shapes.stream().anyMatch(x -> x.kind() == FrameEffects.ShapeKind.RIFT && x.at().length() < 0.01));
        Vec3d rift = new Vec3d(0, 2.5, 0);
        assertTrue("8: камера приближается", cam.sample(640, r).pos().distance(rift) < cam.sample(462, r).pos().distance(rift) - 5);
        assertTrue("9: надпись", fx.sample(560).texts.stream().anyMatch(x -> x.full().equals("Ты действительно думал, что это конец?")));
        assertEquals("10: чёрный экран", 1, fx.sample(655).fade, 0);
        assertTrue("11: логотип", fx.sample(760).texts.stream().anyMatch(x -> x.kind() == FrameEffects.TextKind.IMAGE));
        assertTrue("12: музыка", s.clips.stream().anyMatch(c -> c.type == ClipType.MUSIC && c.start >= 640));
    }

    @Test public void animationsParseAndLoopSeamlessly() throws IOException {
        for (java.nio.file.Path p : list(RES.resolve("assets/echocinematic/cinematic_animations"))) {
            Animation a = Animation.parse(JsonParser.parseString(Files.readString(p)).getAsJsonObject());
            assertFalse(a.bones().isEmpty());
            if (a.loop) for (Animation.Bone b : a.bones()) assertArrayEquals(p + " " + b, a.sample(b, 0), a.sample(b, a.length - 1e-6), 0.05);
        }
        for (Param q : ClipType.EMOTION.params) for (String e : q.options())
            if (q.key().equals("emotion") && !e.equals("neutral")) assertTrue(e, Files.exists(RES.resolve("assets/echocinematic/cinematic_animations/emotion_" + e + ".json")));
    }

    @Test public void schemaDefaultsAreValid() {
        for (ClipType t : ClipType.values()) for (Param p : t.params) {
            if (p.def().isEmpty()) continue;
            assertNull(t + "." + p.key() + "=" + p.def(), p.check(p.parse(p.def())));
        }
        assertThrows(IllegalArgumentException.class, () -> ClipType.CAMERA.param("fov").parse("abc"));
    }

    @Test public void miragesAreBuiltInPlace() {
        Scene s = scene("", "{\"type\":\"mirage\",\"shape\":\"island\",\"at\":[0,0,0],\"size\":6}");
        List<Mirage.Block> b = Mirage.build(s.clips.get(0));
        assertTrue(b.stream().anyMatch(x -> x.x() == 0 && x.y() == -1 && x.z() == 0));
        assertTrue("блоки не должны закрывать NPC", b.stream().noneMatch(x -> x.y() >= 0));
        assertEquals(b.size(), b.stream().map(x -> x.x() + "," + x.y() + "," + x.z()).distinct().count());
    }

    /** Лимита NPC нет: тысяча актёров считается с большим запасом на тик (50 мс). */
    @Test public void thousandActorsFitInATick() {
        StringBuilder a = new StringBuilder(), c = new StringBuilder();
        for (int i = 0; i < 1000; i++) {
            a.append(i > 0 ? "," : "").append("{\"id\":\"n").append(i).append("\",\"pos\":[").append(i).append(",0,0]}");
            c.append(i > 0 ? "," : "").append("{\"type\":\"action\",\"duration\":200,\"actor\":\"n").append(i).append("\",\"action\":\"walk\",\"points\":[[").append(i).append(",0,20]]}");
        }
        ActorSampler s = new ActorSampler(scene(a.toString(), c.toString()));
        long best = Long.MAX_VALUE;
        for (int t = 0; t < 60; t++) {
            long n = System.nanoTime();
            for (int i = 0; i < 1000; i++) s.sample("n" + i, t);
            best = Math.min(best, System.nanoTime() - n);
        }
        System.out.println("1000 NPC за тик: " + best / 1e6 + " мс");
        assertTrue(best < 25_000_000);
    }

    private static List<java.nio.file.Path> bundled(String dir) throws IOException { return list(RES.resolve("echocinematic_defaults").resolve(dir)); }

    private static List<java.nio.file.Path> list(java.nio.file.Path dir) throws IOException {
        try (Stream<java.nio.file.Path> s = Files.list(dir)) { return s.sorted().toList(); }
    }
}
