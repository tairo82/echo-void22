package com.echovoid.cinematic.client.fx;

import com.echovoid.cinematic.*;
import com.echovoid.cinematic.client.ClientSession;
import com.echovoid.cinematic.core.eval.*;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Окружение сцены только у зрителя: частицы, погода, время, источники света и декорации-миражи.
 * Всё подменяется в клиентской копии мира и возвращается обратно; сервер об этом не знает.
 */
public final class Ambience {
    /** Без обновления соседей: песок не посыпется, факелы не отвалятся. */
    private static final int FLAGS = 2 | 16;
    private static final int BLOCKS_PER_TICK = 6000;

    private final ClientSession session;
    private final RandomSource random = RandomSource.create();
    private ClientLevel level;
    private final Map<String, Placed> placed = new HashMap<>();
    private boolean dirty;
    private float realRain, realThunder, setRain = Float.NaN, setThunder = Float.NaN;

    /** Декорация одного клипа: что ещё предстоит поставить и что вернуть. */
    private static final class Placed {
        final Deque<Map.Entry<BlockPos, BlockState>> pending = new ArrayDeque<>();
        final Map<BlockPos, BlockState> original = new LinkedHashMap<>();
        final Map<BlockPos, BlockState> wanted = new HashMap<>();
        String signature;
        boolean onlyAir;
        int settled;
    }

    public Ambience(ClientSession session) { this.session = session; }

    public void invalidate() { dirty = true; }

    public void tick(double t) {
        ClientLevel now = Minecraft.getInstance().level;
        if (now == null) return;
        if (now != level) { // смена измерения: старый мир уже выгружен, возвращать нечего
            placed.clear();
            level = now;
            setRain = setThunder = Float.NaN;
        }
        weather();
        dayTime();
        blocks(t);
        if (!session.paused) {
            for (Clip c : session.scene.clips) {
                if (c.start > t) break;
                if (!c.activeAt(t)) continue;
                if (c.type == ClipType.PARTICLES) particles(c);
                else if (c.type == ClipType.SMOKE) smoke(c);
            }
            if ((int) t % 16 == 0) emotions(t);
        }
    }

    /** Вызывается и перед каждым кадром: раз в секунду сервер присылает своё время, и без этого небо мигало бы. */
    public void dayTime() {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != null && session.fx.dayTime >= 0) now.setDayTime(Math.floorDiv(now.getDayTime(), 24000L) * 24000 + session.fx.dayTime);
    }

    private void weather() {
        float rain = level.getRainLevel(1), thunder = level.getThunderLevel(1);
        if (Float.isNaN(setRain) || rain != setRain) realRain = rain; // пришла настоящая погода с сервера — запоминаем для возврата
        if (Float.isNaN(setThunder) || thunder != setThunder) realThunder = thunder;
        if (session.fx.rain < 0) {
            if (!Float.isNaN(setRain)) resetWeather();
            return;
        }
        level.setRainLevel((float) session.fx.rain);
        level.setThunderLevel((float) session.fx.thunder);
        setRain = level.getRainLevel(1);
        setThunder = level.getThunderLevel(1);
    }

    private void resetWeather() {
        level.setRainLevel(realRain);
        level.setThunderLevel(realThunder);
        setRain = setThunder = Float.NaN;
    }

    private void blocks(double t) {
        Set<String> active = new HashSet<>();
        for (Clip c : session.scene.clips) {
            if (c.type != ClipType.MIRAGE && c.type != ClipType.LIGHT || !c.activeAt(t)) continue;
            active.add(c.id);
            Placed p = placed.get(c.id);
            if (p != null && dirty && !p.signature.equals(c.params.toString())) { undo(p); p = null; }
            if (p == null) placed.put(c.id, plan(c));
        }
        dirty = false;
        placed.entrySet().removeIf(e -> {
            if (active.contains(e.getKey())) return false;
            undo(e.getValue());
            return true;
        });
        // Сервер мог прислать чанк заново и стереть декорацию: такие блоки ставим ещё раз.
        if (level.getGameTime() % 4 == 0) for (Placed p : placed.values()) {
            if (!p.pending.isEmpty()) continue;
            for (Map.Entry<BlockPos, BlockState> e : p.original.entrySet()) {
                BlockState want = p.wanted.get(e.getKey());
                if (want == e.getValue() || !loaded(e.getKey())) continue;
                BlockState is = level.getBlockState(e.getKey());
                if (is != want && (is == e.getValue() || is.isAir())) p.pending.add(Map.entry(e.getKey(), want));
            }
        }
        for (Placed p : placed.values()) if (p.pending.isEmpty() && p.settled < 121 && (++p.settled == 30 || p.settled == 120)) redraw(p);
        for (Placed p : placed.values()) if (p.pending.isEmpty() && (p.settled == 40 || p.settled == 65 || p.settled == 90 || p.settled == 118)) relight(p, p.settled < 118);
        int budget = BLOCKS_PER_TICK;
        for (Placed p : placed.values()) {
            for (int n = p.pending.size(); n > 0 && budget > 0; n--, budget--) {
                Map.Entry<BlockPos, BlockState> b = p.pending.poll();
                if (!loaded(b.getKey())) { p.pending.add(b); continue; } // чанк ещё едет с сервера
                BlockState old = level.getBlockState(b.getKey());
                if (old.hasBlockEntity() || p.onlyAir && !old.isAir()) continue; // сундуки и подобное не подменяем
                p.original.putIfAbsent(b.getKey(), old);
                p.wanted.put(b.getKey(), b.getValue());
                level.setBlock(b.getKey(), b.getValue(), FLAGS);
            }
        }
    }

    /** ClientLevel.hasChunkAt всегда отвечает «да», поэтому спрашиваем сам кэш: пришёл ли чанк с сервера. */
    private boolean loaded(BlockPos p) {
        return level.getChunkSource().getChunk(p.getX() >> 4, p.getZ() >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null;
    }

    /** Участки мира, собранные до прихода соседних чанков, могут остаться пустыми: просим собрать их ещё раз. */
    private void redraw(Placed p) {
        Set<net.minecraft.core.SectionPos> sections = new HashSet<>();
        int missing = 0;
        for (Map.Entry<BlockPos, BlockState> e : p.wanted.entrySet()) {
            sections.add(net.minecraft.core.SectionPos.of(e.getKey()));
            if (level.getBlockState(e.getKey()) != e.getValue()) missing++;
        }
        for (net.minecraft.core.SectionPos q : sections) Minecraft.getInstance().levelRenderer.setSectionDirty(q.x(), q.y(), q.z());
        if (p.wanted.size() > 1000) EchoCinematic.LOG.info("Декорация собрана: блоков {}, участков {}, не на месте {}", p.wanted.size(), sections.size(), missing);
    }

    /**
     * Свет чанка с сервера может прийти позже блоков декорации и затереть посчитанный — тогда целый участок остаётся чёрным.
     * Над самым верхним блоком столба небо обязано светить на 15; где это не так, участок ставим заново, и свет считается ещё раз.
     */
    private void relight(Placed p, boolean fix) {
        Map<Long, BlockPos> top = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : p.wanted.entrySet()) if (!e.getValue().isAir())
            top.merge(net.minecraft.world.level.ChunkPos.asLong(e.getKey().getX(), e.getKey().getZ()), e.getKey(), (x, y) -> x.getY() > y.getY() ? x : y);
        Set<net.minecraft.core.SectionPos> bad = new HashSet<>();
        int columns = 0;
        for (BlockPos q : top.values()) {
            BlockPos up = q.above();
            if (level.getBrightness(net.minecraft.world.level.LightLayer.SKY, up) < 15) {
                columns++;
                bad.add(net.minecraft.core.SectionPos.of(q));
            }
        }
        if (p.wanted.size() > 1000) EchoCinematic.LOG.info("Декорация: столбов без света {} из {}, участков {}", columns, top.size(), bad.size());
        if (!fix || bad.isEmpty()) return;
        for (Map.Entry<BlockPos, BlockState> e : p.wanted.entrySet()) {
            if (e.getValue().isAir() || !bad.contains(net.minecraft.core.SectionPos.of(e.getKey()))) continue;
            level.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), FLAGS);
            p.pending.add(Map.entry(e.getKey(), e.getValue()));
        }
    }

    private Placed plan(Clip c) {
        Placed p = new Placed();
        p.signature = c.params.toString();
        int ox = (int) Math.floor(session.origin.x), oy = (int) Math.floor(session.origin.y), oz = (int) Math.floor(session.origin.z);
        if (c.type == ClipType.LIGHT) {
            Vec3d v = c.vec("at", Vec3d.ZERO);
            int light = (int) Math.max(0, Math.min(15, c.num("level")));
            p.onlyAir = true;
            p.pending.add(Map.entry(BlockPos.containing(session.origin.x + v.x(), session.origin.y + v.y(), session.origin.z + v.z()),
                Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light)));
            return p;
        }
        Map<String, BlockState> states = new HashMap<>();
        for (Mirage.Block b : c.str("shape").equals("model") ? model(c) : Mirage.build(c)) {
            BlockState s = states.computeIfAbsent(b.id(), k -> {
                try { // понимает и свойства: minecraft:oak_stairs[facing=east]
                    return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), k, false).blockState();
                } catch (CommandSyntaxException e) {
                    EchoCinematic.LOG.warn("Декорация {}: неизвестный блок {}", c.id, k);
                    return Blocks.AIR.defaultBlockState();
                }
            });
            if (!s.hasBlockEntity()) p.pending.add(Map.entry(new BlockPos(ox + b.x(), oy + b.y(), oz + b.z()), s));
        }
        return p;
    }

    private static List<Mirage.Block> model(Clip c) {
        ResourceLocation id = ResourceLocation.tryParse(c.str("model"));
        if (id == null) return List.of();
        try (Reader r = Minecraft.getInstance().getResourceManager().openAsReader(id.withPath(p -> "cinematic_props/" + p + ".json"))) {
            return Mirage.model(JsonParser.parseReader(r).getAsJsonObject(), c.vec("at", Vec3d.ZERO));
        } catch (IOException | RuntimeException e) {
            EchoCinematic.LOG.warn("Декорация {}: {}", c.str("model"), e.toString());
            return List.of();
        }
    }

    private void undo(Placed p) {
        List<Map.Entry<BlockPos, BlockState>> all = new ArrayList<>(p.original.entrySet());
        Collections.reverse(all);
        for (Map.Entry<BlockPos, BlockState> e : all) if (loaded(e.getKey())) level.setBlock(e.getKey(), e.getValue(), FLAGS);
        p.original.clear();
    }

    public void restore() {
        if (level == null || level != Minecraft.getInstance().level) return;
        placed.values().forEach(this::undo);
        placed.clear();
        if (!Float.isNaN(setRain)) resetWeather();
    }

    private Vec3d center(Clip c) {
        String actor = c.type == ClipType.PARTICLES ? c.str("actor") : "";
        Entity e = actor.isEmpty() ? null : session.entity(actor);
        Vec3d at = c.vec("at", Vec3d.ZERO);
        return e != null ? at.add(e.getX(), e.getY(), e.getZ()) : at.add(session.origin.x, session.origin.y, session.origin.z);
    }

    private int amount(double count) {
        double n = Math.min(500, count) * Config.PARTICLE_DENSITY.get();
        return (int) n + (random.nextDouble() < n - Math.floor(n) ? 1 : 0);
    }

    private void particles(Clip c) {
        ResourceLocation id = ResourceLocation.tryParse(c.str("particle"));
        if (id == null || !(BuiltInRegistries.PARTICLE_TYPE.get(id) instanceof SimpleParticleType type)) return;
        Vec3d o = center(c);
        double size = c.num("size"), speed = c.num("speed"), rise = c.num("rise");
        for (int i = amount(c.num("count")); i > 0; i--) {
            double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * size;
            Vec3d d = switch (c.str("shape")) {
                case "ring" -> new Vec3d(Math.cos(a) * size, 0, Math.sin(a) * size);
                case "disc" -> new Vec3d(Math.cos(a) * r, 0, Math.sin(a) * r);
                case "column" -> new Vec3d(Math.cos(a) * r, random.nextDouble() * c.num("height"), Math.sin(a) * r);
                case "sphere" -> {
                    double u = random.nextDouble() * 2 - 1, k = Math.sqrt(1 - u * u) * size;
                    yield new Vec3d(Math.cos(a) * k, u * size, Math.sin(a) * k);
                }
                default -> new Vec3d(random.nextGaussian() * 0.1, random.nextGaussian() * 0.1, random.nextGaussian() * 0.1);
            };
            level.addParticle(type, true, o.x() + d.x(), o.y() + d.y(), o.z() + d.z(), random.nextGaussian() * speed, random.nextGaussian() * speed + rise, random.nextGaussian() * speed);
        }
    }

    private void smoke(Clip c) {
        Vec3d o = center(c);
        ParticleOptions type = c.bool("dense") ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE;
        for (int i = amount(c.num("count")); i > 0; i--) {
            double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * c.num("size");
            level.addParticle(type, true, o.x() + Math.cos(a) * r, o.y(), o.z() + Math.sin(a) * r, 0, c.num("rise"), 0);
        }
    }

    /** Значок над головой помогает прочитать эмоцию на общем плане. */
    private void emotions(double t) {
        for (Actor a : session.scene.actors) {
            Entity e = session.entity(a.id);
            ActorState s = session.sampler().sample(a.id, t);
            if (e == null || s == null || !s.visible || s.animation.equals("death")) continue;
            ParticleOptions type = switch (s.emotion) {
                case "love" -> ParticleTypes.HEART;
                case "angry" -> ParticleTypes.ANGRY_VILLAGER;
                case "happy" -> ParticleTypes.HAPPY_VILLAGER;
                case "sad", "scared" -> ParticleTypes.SPLASH;
                default -> null;
            };
            if (type != null) level.addParticle(type, true, e.getX() + random.nextGaussian() * 0.25, e.getY() + 2.05, e.getZ() + random.nextGaussian() * 0.25, 0, 0, 0);
        }
    }
}
