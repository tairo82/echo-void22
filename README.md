# Echo Cinematic Engine

Кинематографическая система проекта «Эхо Пустоты» для Minecraft 1.21.1 (NeoForge, Java 21): сцены, камеры, монтажная шкала, диалоги, эффекты и запись MP4.

**Все роли исполняют только NPC.** Сцена, в которой роль указывает на реального игрока, не загрузится. Скин вида `player:Ник` берёт только внешность. Реальные игроки в кадре не рисуются. Лимита на число NPC в коде нет.

## Состояние проекта

Версия 0.2.0 собирается Gradle, автотесты проходят. Мод запускался в настоящем клиенте и на сервере автоматическим тестом, но живой игрой с людьми ещё не проверен. Что проверено и что нет — в [docs/STATUS.md](docs/STATUS.md). Прочитайте его до установки на сервер.

## Сборка

Нужны JDK 21 и интернет.

```
./gradlew build          # Windows: gradlew.bat build
./gradlew runClient      # запустить игру с модом
```

Готовый файл: `build/libs/echocinematic-neoforge-1.21.1-0.2.0.jar`. Если проект лежит на GitHub, его соберёт `.github/workflows/build.yml`, а jar появится в артефактах сборки.

## Установка

1. Установите NeoForge 21.1.x на клиент и сервер.
2. Положите jar в `mods` **и на сервере, и у каждого игрока**.
3. Для записи видео установите [FFmpeg](https://ffmpeg.org/download.html) на компьютер того, кто записывает. Если `ffmpeg` нет в PATH, укажите путь в `config/echocinematic-client.toml`.

## Первые пять минут

```
/cinematic play rift_awakening        демо «Пробуждение Разлома»
/cinematic play season1_trailer        трейлер первого сезона по лору
/cinematic play two_voices            диалог двух NPC с разными концовками
/cinematic editor rift_awakening      открыть сцену в редакторе
/cinematic record rift_awakening      записать 1080p60 в папку cinematics
```

F7 открывает Cinematic Director.

## Команды

| Команда | Что делает |
|---|---|
| `/cinematic` | Открыть Cinematic Director |
| `/cinematic create <id>` | Новая сцена |
| `/cinematic editor [сцена]` | Список или редактор сцены |
| `/cinematic play <сцена> [зрители] [x y z]` | Показать сцену. `@a` — всем, ник — приватно |
| `/cinematic project <проект> [зрители]` | Показать все сцены проекта подряд |
| `/cinematic stop [all]` | Остановить свой показ или все |
| `/cinematic reload` | Перечитать файлы |
| `/cinematic camera` | Свободная камера |
| `/cinematic camera add <сцена> [тики]` | Добавить план с вашей точки (для сцен с мировыми координатами) |
| `/cinematic npc spawn\|remove\|behavior\|route` | NPC в мире |
| `/cinematic actors <сцена> [роль] [npc]` | Список ролей или назначение NPC на роль |
| `/cinematic record <сцена> [fps ширина высота] [draft\|high\|master] [замедление]` | Запись. 4K: `30 3840 2160 master 8`. Замедление 2–20 нужно для плавности: игра идёт медленнее, видео — с обычной скоростью. Работает, когда на сервере один игрок |
| `/cinematic flag [имя] [значение\|clear]` | Сюжетные флаги |

**Права** (LuckPerms и другие): `echocinematic.play`, `echocinematic.edit`, `echocinematic.npc`, `echocinematic.record`. Без плагина прав нужен уровень оператора 2 (`config/echocinematic-common.toml`).

## Редактор

- Щелчок по линейке — перемотка. Перетаскивание клипа — перенос, за края — длительность. Alt отключает прилипание.
- Правая кнопка по дорожке — новый клип.
- Пробел — пуск и пауза, стрелки — шаг, Shift+стрелки — секунда, F — вся сцена на экран.
- Ctrl+колесо — масштаб. Ctrl+C, V, D, Z, S — копировать, вставить, дублировать, отменить, сохранить. Del — удалить.
- «Облететь и поставить точки» у камеры: летите, нажимайте K, затем Esc.
- Наведите курсор на название параметра — внизу появится подсказка.

## Файлы

```
config/echocinematic/scenes/*.json      сцены
config/echocinematic/projects/*.json    проекты трейлеров
config/echocinematic/npcs/*.json        библиотека NPC
<мир>/echocinematic_flags.json          сюжетные флаги
cinematics/*.mp4                        готовые видео
```

Документация: [сценарии](docs/SCENES.md) · [все клипы и параметры](docs/CLIPS.md) · [скины, анимации и звуки](docs/ASSETS.md) · [устройство кода](docs/ARCHITECTURE.md) · [состояние](docs/STATUS.md)
