# Как писать сцены

Время — в тиках: 20 тиков = 1 секунда. Координаты — относительно точки запуска, если не указано `"absolute": true`. Поворот: 0 = +Z, 90 = −X.

## Минимальная сцена

```json
{
  "scene": "hello",
  "duration": 120,
  "camera": { "type": "cinematic", "points": [[4, 2, 6], [-4, 2, 6]], "target": "echo" },
  "actors": [ { "npc": "echo", "pos": [0, 0, 0] } ],
  "dialogues": [ { "start": 20, "duration": 80, "actor": "echo", "text": "Ты меня слышишь?" } ],
  "sounds": [],
  "effects": [ { "type": "fade", "mode": "in", "start": 0, "duration": 20 } ]
}
```

`"npc": "echo"` берёт внешность и характер из библиотеки. Без неё роль описывается полностью: `id`, `name`, `skin`, `slim`, `pos`, `yaw`, `emotion`, `mainHand`, `personality`.

Разделы `camera`, `cameras`, `dialogues`, `sounds`, `effects`, `events` — удобная запись для ручного письма. Редактор сохраняет всё в один раздел `timeline`.

## Последовательность и параллель

```json
"events": [
  { "type": "action", "actor": "echo", "action": "walk", "points": [[3, 0, 0]], "duration": 60 },
  { "delay": 10 },
  { "parallel": [
      { "type": "action", "actor": "echo", "action": "wave", "duration": 40 },
      { "type": "dialogue", "actor": "echo", "text": "Привет!", "duration": 60 }
  ] },
  { "type": "flash", "duration": 10, "wait": false }
]
```

`"wait": false` — следующий шаг начнётся, не дожидаясь этого. В `timeline` можно привязать клип к другому: `"after": "id клипа", "delay": 5`.

## Условия и концовки

```json
"conditions": [ { "type": "flag", "key": "chapter", "equals": "2" } ],
"next": [
  { "scene": "ending_light", "conditions": [ { "type": "flag", "key": "trust", "equals": "true" } ] },
  { "scene": "ending_void" }
]
```

`conditions` решает, можно ли запустить сцену. После окончания выбирается первый подходящий вариант из `next`.

| Условие | Поля |
|---|---|
| `flag` | `key`, необязательное `equals` |
| `viewers` | `min`, `max` |
| `time` | `from`, `to` (0–24000, можно через полночь) |
| `random` | `chance` 0..1 |
| `all`, `any`, `not` | `of` |

Клип `flag` записывает флаг посреди сцены, клип `branch` сразу переходит к другой сцене или моменту. В предпросмотре редактора логика не выполняется, чтобы не испортить сюжет.

## Большие сцены

- `"anchor": [x, y, z]` — где стоят зрители. Ставьте в середину съёмочной зоны: NPC дальше дистанции симуляции от этой точки замирают.
- `"actor": "choir_*"` — одно действие сразу для всех NPC, чей id начинается с `choir_`.
- `mirage` с `"shape": "model"` ставит декорацию из файла `assets/<пак>/cinematic_props/имя.json`.

## Мир не меняется

Декорации (`mirage`), свет, погода и время существуют только у зрителя. На сервере этих блоков нет, поэтому сцена не может повредить постройки. Блоки с инвентарём не подменяются.
