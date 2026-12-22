package com.echovoid.cinematic.server;

import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.model.SceneParser.SceneException;
import com.echovoid.cinematic.entity.*;
import com.echovoid.cinematic.net.Network;
import com.google.gson.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Команда /cinematic. */
public final class CinematicCommand {
    private static final SuggestionProvider<CommandSourceStack> SCENES = ids(() -> SceneStore.INSTANCE.sceneIds());
    private static final SuggestionProvider<CommandSourceStack> PROJECTS = ids(() -> SceneStore.INSTANCE.projectIds());
    private static final SuggestionProvider<CommandSourceStack> NPCS = ids(() -> SceneStore.INSTANCE.npcIds());

    private CinematicCommand() {}

    private static SuggestionProvider<CommandSourceStack> ids(Supplier<Set<String>> source) {
        return (ctx, b) -> SharedSuggestionProvider.suggest(source.get(), b);
    }

    private interface Action { String run(CommandContext<CommandSourceStack> c) throws CommandSyntaxException; }

    /** Выполняет действие; SceneException превращает в понятную ошибку команды. */
    private static com.mojang.brigadier.Command<CommandSourceStack> run(Action a) {
        return c -> {
            try {
                String text = a.run(c);
                if (!text.isEmpty()) c.getSource().sendSuccess(() -> Component.literal(text), false);
                return 1;
            } catch (SceneException e) {
                c.getSource().sendFailure(Component.literal(e.getMessage()));
                return 0;
            }
        };
    }

    private static String arg(CommandContext<CommandSourceStack> c, String n) { return StringArgumentType.getString(c, n); }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("cinematic")
            .requires(s -> Permissions.has(s, Permissions.PLAY) || Permissions.has(s, Permissions.EDIT) || Permissions.has(s, Permissions.NPC))
            .executes(run(c -> {
                if (c.getSource().getEntity() instanceof ServerPlayer p && Permissions.has(p, Permissions.EDIT)) { EditorService.sendBrowser(p, true); return ""; }
                return "Echo Cinematic Engine: create, editor, play, project, stop, reload, camera, npc, actors, record, flag";
            }))
            .then(Commands.literal("create").requires(s -> Permissions.has(s, Permissions.EDIT))
                .then(Commands.argument("scene", StringArgumentType.word()).executes(run(CinematicCommand::create))))
            .then(Commands.literal("editor").requires(s -> Permissions.has(s, Permissions.EDIT))
                .executes(run(c -> { EditorService.sendBrowser(c.getSource().getPlayerOrException(), true); return ""; }))
                .then(Commands.argument("scene", StringArgumentType.word()).suggests(SCENES)
                    .executes(run(c -> { EditorService.sendScene(c.getSource().getPlayerOrException(), arg(c, "scene")); return ""; }))))
            .then(Commands.literal("play").requires(s -> Permissions.has(s, Permissions.PLAY))
                .then(Commands.argument("scene", StringArgumentType.word()).suggests(SCENES)
                    .executes(run(c -> play(c, List.of(c.getSource().getPlayerOrException()), c.getSource().getPosition())))
                    .then(Commands.argument("viewers", EntityArgument.players())
                        .executes(run(c -> play(c, EntityArgument.getPlayers(c, "viewers"), c.getSource().getPosition())))
                        .then(Commands.argument("at", Vec3Argument.vec3())
                            .executes(run(c -> play(c, EntityArgument.getPlayers(c, "viewers"), Vec3Argument.getVec3(c, "at"))))))))
            .then(Commands.literal("project").requires(s -> Permissions.has(s, Permissions.PLAY))
                .then(Commands.argument("project", StringArgumentType.word()).suggests(PROJECTS)
                    .executes(run(c -> project(c, List.of(c.getSource().getPlayerOrException()))))
                    .then(Commands.argument("viewers", EntityArgument.players()).executes(run(c -> project(c, EntityArgument.getPlayers(c, "viewers")))))))
            .then(Commands.literal("stop").requires(s -> Permissions.has(s, Permissions.PLAY))
                .executes(run(c -> {
                    if (c.getSource().getEntity() instanceof ServerPlayer p && Director.of(p) != null) { Director.stop(Director.of(p)); return "Сцена остановлена"; }
                    return "Остановлено показов: " + Director.stopAll();
                }))
                .then(Commands.literal("all").executes(run(c -> "Остановлено показов: " + Director.stopAll()))))
            .then(Commands.literal("reload").requires(s -> Permissions.has(s, Permissions.EDIT)).executes(run(c -> {
                SceneStore.INSTANCE.reload();
                List<String> errors = SceneStore.INSTANCE.errors();
                errors.forEach(e -> c.getSource().sendFailure(Component.literal(e)));
                return "Загружено сцен: " + SceneStore.INSTANCE.sceneIds().size() + ", NPC: " + SceneStore.INSTANCE.npcIds().size();
            })))
            .then(Commands.literal("camera").requires(s -> Permissions.has(s, Permissions.EDIT))
                .executes(run(c -> { Network.control(c.getSource().getPlayerOrException(), "freecam", 0, 0, false); return ""; }))
                .then(Commands.literal("add").then(Commands.argument("scene", StringArgumentType.word()).suggests(SCENES)
                    .executes(run(c -> addCamera(c, 60)))
                    .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 72000)).executes(run(c -> addCamera(c, IntegerArgumentType.getInteger(c, "ticks"))))))))
            .then(npc())
            .then(Commands.literal("actors").requires(s -> Permissions.has(s, Permissions.EDIT))
                .then(Commands.argument("scene", StringArgumentType.word()).suggests(SCENES)
                    .executes(run(c -> {
                        Scene s = EditorService.scene(arg(c, "scene"));
                        if (s.actors.isEmpty()) return "В сцене нет ролей";
                        StringBuilder b = new StringBuilder("Роли сцены «" + s.title + "»:");
                        for (Actor a : s.actors) b.append("\n ").append(a.id).append(" — ").append(a.displayName());
                        return b.toString();
                    }))
                    .then(Commands.argument("role", StringArgumentType.word())
                        .suggests((c, b) -> {
                            Scene s = SceneStore.INSTANCE.scene(StringArgumentType.getString(c, "scene"));
                            return SharedSuggestionProvider.suggest(s == null ? List.<String>of() : s.actors.stream().map(a -> a.id).toList(), b);
                        })
                        .then(Commands.argument("npc", StringArgumentType.word()).suggests(NPCS).executes(run(CinematicCommand::cast))))))
            .then(Commands.literal("record").requires(s -> Permissions.has(s, Permissions.RECORD))
                .then(Commands.argument("scene", StringArgumentType.word()).suggests(SCENES)
                    .executes(run(c -> record(c, 60, 1920, 1080, "high")))
                    .then(Commands.argument("fps", IntegerArgumentType.integer(10, 120))
                        .then(Commands.argument("width", IntegerArgumentType.integer(320, 7680))
                            .then(Commands.argument("height", IntegerArgumentType.integer(180, 4320))
                                .executes(run(c -> record(c, i(c, "fps"), i(c, "width"), i(c, "height"), "high")))
                                .then(Commands.argument("quality", StringArgumentType.word())
                                    .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("draft", "high", "master"), b))
                                    .executes(run(c -> record(c, i(c, "fps"), i(c, "width"), i(c, "height"), arg(c, "quality"))))
                                    .then(Commands.argument("slow", IntegerArgumentType.integer(1, 20))
                                        .executes(run(c -> record(c, i(c, "fps"), i(c, "width"), i(c, "height"), arg(c, "quality") + "x" + i(c, "slow")))))))))))
            .then(Commands.literal("flag").requires(s -> Permissions.has(s, Permissions.EDIT))
                .executes(run(c -> StoryFlags.all().isEmpty() ? "Флагов нет" : "Флаги: " + StoryFlags.all()))
                .then(Commands.argument("key", StringArgumentType.word())
                    .then(Commands.literal("clear").executes(run(c -> { StoryFlags.set(arg(c, "key"), ""); return "Флаг удалён"; })))
                    .then(Commands.argument("value", StringArgumentType.word()).executes(run(c -> {
                        StoryFlags.set(arg(c, "key"), arg(c, "value"));
                        return arg(c, "key") + " = " + arg(c, "value");
                    }))))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> npc() {
        return Commands.literal("npc").requires(s -> Permissions.has(s, Permissions.NPC))
            .executes(run(c -> "Библиотека NPC: " + String.join(", ", SceneStore.INSTANCE.npcIds())))
            .then(Commands.literal("spawn").then(Commands.argument("npc", StringArgumentType.word()).suggests(NPCS).executes(run(c -> {
                Vec3 at = c.getSource().getPosition();
                CinematicNpc e = EditorService.spawnNpc(c.getSource().getLevel(), arg(c, "npc"), at, c.getSource().getRotation().y);
                return "NPC «" + e.profile().look.displayName() + "» появился";
            }))))
            .then(Commands.literal("remove").executes(run(c -> {
                CinematicNpc e = nearest(c);
                e.discard();
                return "NPC «" + e.profile().look.displayName() + "» убран";
            })))
            .then(Commands.literal("behavior").then(Commands.argument("mode", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(NpcProfile.BEHAVIORS, b)).executes(run(c -> {
                    if (!NpcProfile.BEHAVIORS.contains(arg(c, "mode"))) throw new SceneException("Доступно: " + String.join(", ", NpcProfile.BEHAVIORS));
                    CinematicNpc e = nearest(c);
                    e.profile().behavior = arg(c, "mode");
                    return e.profile().look.displayName() + ": поведение " + arg(c, "mode");
                }))))
            .then(Commands.literal("route")
                .then(Commands.literal("add").executes(run(c -> {
                    CinematicNpc e = nearest(c);
                    Vec3 v = c.getSource().getPosition();
                    e.profile().route.add(new Vec3d(v.x, v.y, v.z));
                    e.profile().behavior = "patrol";
                    return "Точка маршрута №" + e.profile().route.size() + " для «" + e.profile().look.displayName() + "»";
                })))
                .then(Commands.literal("clear").executes(run(c -> {
                    CinematicNpc e = nearest(c);
                    e.profile().route.clear();
                    e.profile().behavior = "idle";
                    return "Маршрут очищен";
                }))));
    }

    private static int i(CommandContext<CommandSourceStack> c, String n) { return IntegerArgumentType.getInteger(c, n); }

    private static CinematicNpc nearest(CommandContext<CommandSourceStack> c) {
        Vec3 at = c.getSource().getPosition();
        return c.getSource().getLevel().getEntitiesOfClass(CinematicNpc.class, new AABB(at, at).inflate(32), e -> !e.isStaged()).stream()
            .min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElseThrow(() -> new SceneException("Рядом (32 блока) нет NPC"));
    }

    private static String create(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String id = arg(c, "scene");
        if (!SceneParser.validId(id)) throw new SceneException("Допустимы только a-z, 0-9, _ и -");
        if (SceneStore.INSTANCE.scene(id) != null) throw new SceneException("Сцена «" + id + "» уже есть");
        Scene s = new Scene();
        s.id = id;
        s.title = id;
        s.clips.add(new Clip("camera_1", ClipType.CAMERA, 0, s.duration, JsonParser.parseString("{\"mode\":\"cinematic\",\"points\":[[4,2.5,-5],[-4,2.5,-5]],\"lookAt\":[0,1.4,0]}").getAsJsonObject()));
        SceneStore.INSTANCE.save(s);
        if (c.getSource().getEntity() instanceof ServerPlayer p) EditorService.sendScene(p, id);
        return "Сцена «" + id + "» создана";
    }

    private static String play(CommandContext<CommandSourceStack> c, Collection<ServerPlayer> viewers, Vec3 at) {
        Scene s = EditorService.scene(arg(c, "scene"));
        Director.start(s, c.getSource().getLevel(), at, viewers, false, "");
        return "Показ «" + s.title + "», зрителей: " + viewers.size();
    }

    private static String project(CommandContext<CommandSourceStack> c, Collection<ServerPlayer> viewers) {
        Project p = EditorService.project(arg(c, "project"));
        Director.startProject(p, c.getSource().getLevel(), c.getSource().getPosition(), viewers, "");
        return "Показ проекта «" + p.title + "»";
    }

    private static String record(CommandContext<CommandSourceStack> c, int fps, int w, int h, String quality) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Director.start(EditorService.scene(arg(c, "scene")), p.serverLevel(), ViewerGuard.homeOf(p), List.of(p), false, fps + "x" + w + "x" + h + "x" + quality);
        return "";
    }

    /** Добавляет в конец сцены статичный план с точки зрения администратора. */
    private static String addCamera(CommandContext<CommandSourceStack> c, int ticks) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Scene s = EditorService.scene(arg(c, "scene"));
        if (!s.absolute) throw new SceneException("Команда работает для сцен с \"absolute\": true. Для относительных сцен ставьте точки в редакторе кнопкой «Камера сюда»");
        int start = s.clips.stream().filter(x -> x.type == ClipType.CAMERA).mapToInt(Clip::end).max().orElse(0);
        JsonObject o = new JsonObject(), pt = new JsonObject();
        Vec3 e = p.getEyePosition();
        pt.addProperty("x", Json.round(e.x));
        pt.addProperty("y", Json.round(e.y));
        pt.addProperty("z", Json.round(e.z));
        pt.addProperty("yaw", Json.round(p.getYRot()));
        pt.addProperty("pitch", Json.round(p.getXRot()));
        JsonArray pts = new JsonArray();
        pts.add(pt);
        o.addProperty("mode", "static");
        o.add("points", pts);
        s.clips.add(new Clip(s.freeClipId(ClipType.CAMERA), ClipType.CAMERA, start, ticks, o));
        s.duration = Math.max(s.duration, start + ticks);
        SceneStore.INSTANCE.save(s);
        return "Камера добавлена: " + start + "–" + (start + ticks);
    }

    /** Назначает на роль NPC из библиотеки: внешность и характер меняются, место и действия остаются. */
    private static String cast(CommandContext<CommandSourceStack> c) {
        Scene s = EditorService.scene(arg(c, "scene"));
        Actor role = s.actor(arg(c, "role"));
        if (role == null) throw new SceneException("В сцене нет роли «" + arg(c, "role") + "»");
        NpcProfile n = SceneStore.INSTANCE.npc(arg(c, "npc"));
        if (n == null) throw new SceneException("В библиотеке нет NPC «" + arg(c, "npc") + "»");
        Actor a = n.look;
        a.id = role.id;
        a.pos = role.pos;
        a.yaw = role.yaw;
        a.hidden = role.hidden;
        s.actors.set(s.actors.indexOf(role), a);
        SceneStore.INSTANCE.save(s);
        return "Роль «" + role.id + "» исполнит «" + a.displayName() + "»";
    }
}
