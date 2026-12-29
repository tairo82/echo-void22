package com.echovoid.cinematic.core.model;

import static com.echovoid.cinematic.core.model.Param.*;
import java.util.*;

/** Все типы клипов со схемой параметров: единственный источник правды для редактора, валидатора и документации. */
public enum ClipType {
    CAMERA(Track.CAMERA, "Камера", 100,
        of("mode", "cinematic", "Тип камеры", "static", "follow", "cinematic", "orbit", "first_person", "drone", "tracking", "keyed"),
        json("keys", "Для keyed: [[тик от начала клипа, x, y, z, yaw, pitch, roll, fov], ...]"),
        points("Точки пути: {x,y,z,yaw,pitch,roll,fov} или [x,y,z]"),
        actor("target", "NPC, за которым следует или на которого смотрит камера"),
        vec("lookAt", "Точка, на которую смотрит камера"),
        vec("offset", "Смещение follow-камеры: вправо, вверх, назад"),
        num("radius", 6, "Радиус orbit"), num("radiusTo", 0, "Конечный радиус orbit (0 — без изменения)"),
        num("height", 2, "Высота orbit над целью"),
        num("startAngle", 0, "Начальный угол orbit"), num("sweep", 360, "Угол облёта orbit за клип"),
        num("fov", 70, "Угол обзора"), num("fovTo", 0, "Конечный FOV: плавный зум (0 — без зума)"),
        num("roll", 0, "Наклон камеры"), num("speed", 1, "Скорость прохождения пути"),
        of("easing", "ease_in_out", "Кривая движения", "linear", "ease_in", "ease_out", "ease_in_out", "cubic_bezier"),
        json("bezier", "[x1,y1,x2,y2] для cubic_bezier"), bool("smooth", true, "Сглаживать путь"),
        bool("collide", true, "Не давать follow и orbit заезжать внутрь блоков"),
        num("shake", 0, "Сила дрожания"), num("shakeSpeed", 1, "Частота дрожания"),
        num("dof", 0, "Сила глубины резкости 0..1"), num("focus", 0, "Дистанция фокуса (0 — до цели)"),
        num("blend", 0, "Плавный переход от предыдущей камеры, тиков")),

    ACTION(Track.ACTOR, "Действие NPC", 60,
        actor("actor", "Исполнитель (только NPC). В JSON можно указать группу: choir_*"),
        of("action", "idle", "Действие", "idle", "walk", "run", "jump", "teleport", "turn", "look", "sit", "kneel", "point",
            "wave", "attack", "fall", "death", "interact", "equip", "appear", "vanish", "custom"),
        points("Маршрут walk/run или точка назначения jump/teleport/fall"),
        actor("target", "NPC-цель для look/point/attack/interact"), vec("at", "Точка-цель вместо NPC"),
        num("yaw", 0, "Поворот тела для turn/teleport, либо итоговый для walk/run"),
        num("height", 1.2, "Высота прыжка"), text("animation", "", "Анимация для custom"),
        num("animSpeed", 1, "Скорость анимации"),
        text("item", "", "Предмет для equip, например minecraft:iron_sword"),
        of("hand", "main", "Рука", "main", "off"),
        of("easing", "linear", "Кривая движения", "linear", "ease_in", "ease_out", "ease_in_out"),
        bool("hold", false, "Удерживать позу после окончания клипа"),
        bool("keep", false, "Не прерывать позу: удар на ходу"), bool("smooth", true, "Сглаживать маршрут"), bool("ground", true, "Прижимать к земле при ходьбе")),

    ANIMATION(Track.ANIMATION, "Анимация", 40, actor("actor", "Исполнитель"), text("animation", "wave", "Имя анимации"),
        num("animSpeed", 1, "Скорость"), bool("hold", false, "Удерживать последний кадр")),
    EMOTION(Track.ANIMATION, "Эмоция", 60, actor("actor", "Исполнитель"),
        of("emotion", "neutral", "Эмоция", "neutral", "happy", "sad", "angry", "scared", "surprised", "thoughtful", "love"),
        bool("hold", false, "Сохранить после клипа")),

    SOUND(Track.SOUND, "Звук", 40, text("sound", "minecraft:block.bell.use", "ID звука"), num("volume", 1, "Громкость"),
        num("pitch", 1, "Высота тона"), vec("at", "Точка источника: пространственный звук"),
        actor("actor", "Источник следует за NPC"), num("range", 16, "Радиус слышимости"),
        num("fadeIn", 0, "Нарастание, тиков"), num("fadeOut", 0, "Затухание, тиков"), bool("loop", false, "Повторять до конца клипа")),
    MUSIC(Track.MUSIC, "Музыка", 200, text("sound", "echocinematic:music.theme", "ID музыки"), num("volume", 1, "Громкость"),
        num("pitch", 1, "Высота тона"), num("fadeIn", 20, "Нарастание"), num("fadeOut", 20, "Затухание"), bool("loop", false, "Повторять")),

    DIALOGUE(Track.TEXT, "Реплика", 80, actor("actor", "Говорящий NPC"), text("name", "", "Имя (пусто — имя NPC)"),
        color("nameColor", "#22D3EE", "Цвет имени"), text("text", "", "Текст реплики"), num("delay", 0, "Задержка перед репликой"),
        of("style", "typewriter", "Появление текста", "typewriter", "fade", "words", "instant"), num("cps", 30, "Символов в секунду"),
        text("voice", "", "ID озвучки"), num("voiceVolume", 1, "Громкость озвучки"),
        text("gesture", "talk", "Анимация говорящего"), actor("lookAt", "На кого смотрит говорящий")),
    SUBTITLE(Track.TEXT, "Субтитр", 60, text("text", "", "Текст"), color("color", "#FFFFFF", "Цвет"),
        num("fadeIn", 5, "Появление"), num("fadeOut", 5, "Исчезновение")),
    TITLE(Track.TEXT, "Надпись", 80, text("text", "", "Текст"), text("subtitle", "", "Вторая строка"),
        num("scale", 3, "Размер"), color("color", "#FFFFFF", "Цвет"), num("y", 0.5, "Высота на экране 0..1"),
        of("style", "fade", "Появление", "fade", "typewriter", "words", "instant", "glitch"), num("cps", 20, "Символов в секунду"),
        num("fadeIn", 15, "Появление"), num("fadeOut", 15, "Исчезновение")),
    IMAGE(Track.TEXT, "Картинка", 80, text("texture", "echocinematic:textures/gui/logo.png", "Текстура"),
        num("width", 0.5, "Ширина в долях экрана"), num("aspect", 4, "Ширина / высота картинки"), num("y", 0.5, "Высота на экране 0..1"),
        num("zoom", 0, "Наезд за время клипа"), num("fadeIn", 20, "Появление"), num("fadeOut", 20, "Исчезновение")),

    PARTICLES(Track.PARTICLE, "Частицы", 40, text("particle", "minecraft:portal", "ID частицы"),
        of("shape", "point", "Форма", "point", "ring", "sphere", "column", "disc"), vec("at", "Центр"), actor("actor", "Центр на NPC"),
        num("count", 5, "Частиц за тик"), num("size", 1, "Размер формы"), num("height", 3, "Высота column"),
        num("speed", 0.05, "Скорость"), num("rise", 0, "Скорость вверх")),
    SMOKE(Track.PARTICLE, "Дым", 60, vec("at", "Центр"), num("count", 3, "Частиц за тик"), num("size", 2, "Радиус"),
        num("rise", 0.04, "Скорость подъёма"), bool("dense", true, "Крупные клубы")),

    LIGHT(Track.LIGHT, "Источник света", 60, vec("at", "Позиция"), num("level", 15, "Уровень света 0..15")),
    EXPOSURE(Track.LIGHT, "Экспозиция", 60, num("brightness", 1, "Яркость кадра"), color("tint", "#FFFFFF", "Оттенок света"),
        num("fadeIn", 20, "Нарастание"), num("fadeOut", 20, "Возврат")),
    TIME(Track.LIGHT, "Время суток", 100, num("from", 6000, "Начальное время"), num("to", 6000, "Конечное время"),
        bool("hold", true, "Сохранить до конца сцены")),
    GLOW(Track.LIGHT, "Вспышка света", 20, vec("at", "Позиция"), num("size", 3, "Размер"), color("color", "#8B5CF6", "Цвет"),
        num("intensity", 1, "Сила")),

    WEATHER(Track.WEATHER, "Погода", 100, num("rain", 1, "Дождь 0..1"), num("thunder", 0, "Гроза 0..1"),
        num("fadeIn", 20, "Нарастание"), num("fadeOut", 20, "Затухание")),
    FOG(Track.WEATHER, "Туман", 100, color("color", "#2A1B4A", "Цвет"), num("near", 2, "Начало тумана"), num("far", 40, "Полная непрозрачность"),
        num("fadeIn", 40, "Сгущение"), num("fadeOut", 40, "Рассеивание")),

    FADE(Track.TRANSITION, "Затемнение", 20, of("mode", "out", "in — из цвета, out — в цвет", "in", "out", "hold"),
        color("color", "#000000", "Цвет"), of("easing", "linear", "Кривая", "linear", "ease_in", "ease_out", "ease_in_out")),
    LETTERBOX(Track.TRANSITION, "Киношные полосы", 100, num("size", 0.12, "Высота полосы в долях экрана"),
        num("fadeIn", 15, "Появление"), num("fadeOut", 15, "Исчезновение")),

    FLASH(Track.EFFECT, "Вспышка экрана", 10, color("color", "#FFFFFF", "Цвет"), num("intensity", 1, "Сила")),
    BLUR(Track.EFFECT, "Размытие", 40, num("intensity", 0.5, "Сила 0..1"), num("fadeIn", 10, "Нарастание"), num("fadeOut", 10, "Спад")),
    VIGNETTE(Track.EFFECT, "Виньетка", 100, num("intensity", 0.5, "Сила 0..1"), num("fadeIn", 10, "Нарастание"), num("fadeOut", 10, "Спад")),
    COLOR_GRADE(Track.EFFECT, "Цветокоррекция", 100, num("saturation", 1, "Насыщенность"), num("contrast", 1, "Контраст"),
        color("tint", "#FFFFFF", "Оттенок"), num("fadeIn", 20, "Нарастание"), num("fadeOut", 20, "Спад")),
    DISTORT(Track.EFFECT, "Искажение", 60, num("intensity", 0.5, "Сила 0..1"), num("chromatic", 0.3, "Расслоение цвета"),
        bool("skyOnly", false, "Искажать только небо"), num("fadeIn", 20, "Нарастание"), num("fadeOut", 20, "Спад")),
    SHAKE(Track.EFFECT, "Тряска камеры", 20, num("intensity", 1, "Сила"), num("speed", 1, "Частота"),
        num("fadeIn", 0, "Нарастание"), num("fadeOut", 10, "Спад")),
    RIFT(Track.EFFECT, "Разлом", 120, vec("at", "Основание разлома"), num("height", 5, "Высота"), num("width", 1.6, "Ширина"),
        num("yaw", 0, "Поворот (не задан — всегда лицом к камере)"), color("color", "#8B5CF6", "Цвет краёв"), color("core", "#22D3EE", "Цвет ядра"),
        num("fadeIn", 30, "Раскрытие"), num("fadeOut", 0, "Закрытие")),
    WAVE(Track.EFFECT, "Энергетическая волна", 30, vec("at", "Центр"), num("radius", 14, "Конечный радиус"),
        num("height", 0.8, "Высота гребня"), color("color", "#22D3EE", "Цвет")),
    BEAM(Track.EFFECT, "Энергетический луч", 40, vec("at", "Откуда"), vec("to", "Куда"), num("width", 1, "Толщина"), color("color", "#8B5CF6", "Цвет ореола"),
        color("core", "#FFFFFF", "Цвет ядра"), num("grow", 4, "За сколько тиков луч достаёт до цели"), num("fadeIn", 1, "Нарастание"), num("fadeOut", 6, "Угасание")),
    BOLT(Track.EFFECT, "Молния", 8, vec("at", "Откуда"), vec("to", "Куда"), num("width", 0.12, "Толщина"), num("spread", 0.12, "Излом в долях длины"),
        color("color", "#FFB020", "Цвет ореола"), color("core", "#FFFFFF", "Цвет ядра"), num("fadeIn", 0, "Нарастание"), num("fadeOut", 4, "Угасание")),
    SLASH(Track.EFFECT, "След клинка", 6, vec("at", "Центр дуги"), vec("to", "Куда летит разрез (пусто — на месте)"), num("size", 2.4, "Радиус дуги"),
        num("width", 0.8, "Ширина следа"), num("yaw", 0, "Направление удара"), num("roll", 0, "Наклон дуги: 0 — горизонтально, 90 — вертикально"),
        num("sweep", 150, "Размах дуги, градусов (минус — в другую сторону)"), color("color", "#8B5CF6", "Цвет следа"), color("core", "#FFFFFF", "Цвет кромки"),
        num("fadeIn", 0, "Нарастание"), num("fadeOut", 3, "Угасание")),
    SPHERE(Track.EFFECT, "Энергосфера", 40, vec("at", "Центр"), num("size", 1, "Начальный радиус"), num("sizeTo", 4, "Конечный радиус"),
        num("fill", 0.3, "Непрозрачность оболочки 0..1"), color("color", "#8B5CF6", "Цвет свечения"), color("core", "#0A0418", "Цвет оболочки"),
        of("easing", "ease_out", "Кривая роста", "linear", "ease_in", "ease_out", "ease_in_out"), num("fadeIn", 2, "Появление"), num("fadeOut", 8, "Угасание")),
    HAND(Track.EFFECT, "Рука от первого лица", 100, of("side", "right", "Рука", "right", "left"),
        text("skin", "", "Скин руки (к нему можно положить файл _glow)"), text("item", "", "Предмет в руке"),
        json("keys", "[[тик, вправо, вверх, вперёд, тангаж, рыскание, крен], ...] относительно камеры"),
        num("glow", 0, "Свечение узора в начале 0..1"), num("glowTo", -1, "Свечение в конце (-1 — без изменения)"), bool("linear", false, "Без сглаживания")),
    ITEM(Track.EFFECT, "Летящий предмет или блок", 60, text("item", "minecraft:oak_log", "Предмет"),
        json("keys", "[[тик, x, y, z, поворот x, y, z, размер], ...]"), num("crack", 0, "Трещины в начале 0..10"), num("crackTo", 0, "Трещины в конце"),
        bool("camera", false, "Координаты относительно камеры: вправо, вверх, вперёд"), bool("bright", false, "Светится сам"), bool("linear", false, "Без сглаживания")),
    MIRAGE(Track.EFFECT, "Мираж-декорация", 200,
        of("shape", "monolith", "Форма", "monolith", "island", "arch", "blocks", "model"), vec("at", "Основание"),
        num("size", 8, "Размер"), text("block", "minecraft:obsidian", "Основной блок"), text("accent", "minecraft:crying_obsidian", "Акцентный блок"),
        text("model", "", "Для model: декорация из ресурс-пака, например echocinematic:valley"),
        json("blocks", "Для blocks: [[x,y,z,\"id\"], ...]")),

    FLAG(Track.LOGIC, "Сюжетный флаг", 1, text("key", "", "Имя флага"), text("value", "true", "Значение (пусто — удалить)")),
    BRANCH(Track.LOGIC, "Развилка", 1, json("conditions", "Условия перехода"), text("scene", "", "Перейти к сцене"),
        num("jumpTo", -1, "Или к моменту этой сцены, тик"));

    public final Track track;
    public final String title;
    public final int defaultDuration;
    public final List<Param> params;

    ClipType(Track track, String title, int defaultDuration, Param... params) {
        this.track = track;
        this.title = title;
        this.defaultDuration = defaultDuration;
        this.params = List.of(params);
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public Param param(String key) {
        for (Param p : params) if (p.key().equals(key)) return p;
        return null;
    }

    private static final Map<String, ClipType> BY_ID = new HashMap<>();
    static { for (ClipType t : values()) BY_ID.put(t.id(), t); }

    public static ClipType byId(String id) { return id == null ? null : BY_ID.get(id.toLowerCase(Locale.ROOT)); }
}
