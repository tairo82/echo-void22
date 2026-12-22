# Скины, анимации и звуки

Свои файлы добавляются обычным ресурс-паком (раздайте его через `resource-pack` в `server.properties`).

## Скины

PNG 64×64 в `assets/<пак>/textures/npc/имя.png`, в редакторе — `<пак>:textures/npc/имя.png`. Для тонких рук включите «Тонкие руки».

## Звуки и озвучка

OGG в `assets/<пак>/sounds/`, запись в `assets/<пак>/sounds.json`:

```json
{ "voice.echo_01": { "sounds": [ { "name": "<пак>:echo_01" } ] },
  "music.finale": { "sounds": [ { "name": "<пак>:finale", "stream": true } ] } }
```

В сцене — `<пак>:voice.echo_01`. Пространственные звуки должны быть **моно**, иначе Minecraft не определит направление.

Музыкальная тема, гул и звук Разлома в моде — синтезированные черновики. Замените их своим ресурс-паком: файлы `theme.ogg`, `hum.ogg`, `rift_open.ogg` в `assets/echocinematic/sounds/`. Логотип — `assets/echocinematic/textures/gui/logo.png`.

## Анимации

JSON в `assets/<пак>/cinematic_animations/имя.json` или прямо в сцене, в разделе `animations`.

```json
{ "length": 40, "loop": true, "additive": false,
  "bones": {
    "right_arm": [ { "t": 0, "rot": [-160, 0, 15] }, { "t": 20, "rot": [-160, 0, 42], "ease": "ease_in_out" }, { "t": 40, "rot": [-160, 0, 15] } ],
    "root": [ { "t": 0, "pos": [0, 0, 0] } ]
  } }
```

- Кости: `root`, `head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`.
- `rot` — градусы. X = −90 у руки или ноги — вперёд. Z > 0 у правой руки — в сторону, у левой — наоборот.
- `pos` — пиксели модели: 16 = 1 блок, Y > 0 — вверх.
- `root` двигает всё тело: X = 90 кладёт на спину.
- `additive: true` добавляет движение к текущей позе. Кости, которых нет в файле, продолжают ванильную ходьбу.

Встроенные: `attack`, `bow`, `cast`, `cheer`, `cross_arms`, `death`, `fall`, `idle`, `interact`, `jump`, `kneel`, `laugh`, `nod`, `point`, `recoil`, `shake_head`, `shrug`, `sit`, `talk`, `wave`.
