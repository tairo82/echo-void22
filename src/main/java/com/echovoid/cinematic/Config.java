package com.echovoid.cinematic;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/echocinematic-common.toml и echocinematic-client.toml. */
public final class Config {
    public static final ModConfigSpec COMMON;
    public static final ModConfigSpec.IntValue PERMISSION_LEVEL;

    public static final ModConfigSpec CLIENT;
    public static final ModConfigSpec.BooleanValue POST_SHADERS;
    public static final ModConfigSpec.DoubleValue PARTICLE_DENSITY;
    public static final ModConfigSpec.ConfigValue<String> FFMPEG;
    public static final ModConfigSpec.IntValue RECORD_QUEUE;

    static {
        ModConfigSpec.Builder c = new ModConfigSpec.Builder();
        PERMISSION_LEVEL = c.comment("Уровень оператора, с которого доступны команды и редактор, если нет плагина прав")
            .defineInRange("permissionLevel", 2, 0, 4);
        COMMON = c.build();

        ModConfigSpec.Builder k = new ModConfigSpec.Builder();
        POST_SHADERS = k.comment("Размытие, виньетка, цветокоррекция, искажение. Выключите на очень слабых видеокартах").define("postShaders", true);
        PARTICLE_DENSITY = k.comment("Плотность частиц сцен: 1.0 — как задумал автор").defineInRange("particleDensity", 1.0, 0.0, 4.0);
        FFMPEG = k.comment("Путь к ffmpeg. По умолчанию ищется в PATH").define("ffmpegPath", "ffmpeg");
        RECORD_QUEUE = k.comment("Сколько кадров держать в памяти при записи. Кадр 4K занимает 33 МБ").defineInRange("recordQueue", 8, 2, 64);
        CLIENT = k.build();
    }

    private Config() {}
}
