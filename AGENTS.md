# AGENTS.md

Симулятор муравейника: Java 17, Gradle (wrapper 7.2), Swing GUI, Lombok через плагин io.freefair.lombok. Одномодульный Gradle-проект; CI, линтеры и тесты отсутствуют.

## Сборка и запуск

- Системного JDK нет (`/usr/bin/java` — сломанная заглушка). Перед `./gradlew` выставить `JAVA_HOME`, например:
  `export JAVA_HOME=/Users/sergst/Library/Java/JavaVirtualMachines/axiomjdk-17.0.18`
- Toolchain — Java 17 (`build.gradle`); wrapper — Gradle 7.2.
- Lombok подключается плагином `io.freefair.lombok` 6.2.0 (автоматически добавляет `org.projectlombok:lombok:1.18.20`); не добавлять lombok в `dependencies`.
- Команды: `./gradlew build` (сборка + jar + test/check), `./gradlew test`, `./gradlew compileJava`, `./gradlew clean`, `./gradlew tasks`.
- Линтера/typecheck/форматтера нет, CI нет. Проверка — `./gradlew build`. Тесты JUnit 5 (`useJUnitPlatform`) настроены, но `src/test` отсутствует (`test` = NO-SOURCE).
- Headless-прогон N тиков через инструмент `tools/RunSim.java` (класс `RunSim`): `javac -cp build/classes/java/main -d /tmp/tools_classes tools/RunSim.java`, затем `java -cp /tmp/tools_classes:build/classes/java/main RunSim <N>`. Харнесс останавливает таймер `World`, вручную вызывает `computeWorldTick()` N раз и перенаправляет stdout в файл `anthill_telemetry_<timestamp>.log` (в /tmp).

## Инструменты (tools/)

Throwaway-инструменты живут в каталоге `tools/` (исходники: `tools/RunSim.java`, `tools/WorldMatrix.java`, `tools/RenderFrames.java`):

- `RunSim` — headless-прогон N тиков (см. выше).
- `WorldMatrix` — текстовая матрица клеток по символам (`#`/`g` муравьи, `h` дом, `m` еда, `P` тропа) для тиков `<N>`.
- `RenderFrames` — генерация PNG-кадров фаз: `frame_1` (все еды собраны), `frame_2` (муравьи собраны в одной точке), `frame_3` (после испарения феромона). Рендер — через `World.paint` с цветами приложения. Запуск: `java -cp /tmp/tools_classes:build/classes/java/main RenderFrames /tmp/frames 200 500 25000`.

## Структура и выполнение

- Одномодульный проект (`settings.gradle` задаёт только `rootProject.name`). Исходники: `src/main/java`, пакет `ru.sergst.anthill`; подпакеты `config` (Constants) и `entities` (Ant, AntHome, Entity, Food, World, WorldState); корневой пакет: Main, Telemetry, Util.
- Вход: `ru.sergst.anthill.Main` — JFrame "Ant hill" (Swing) с `World` (JPanel).
- Кнопка «Pause»/«Resume» в главном окне (нижняя панель) — стоп/старт таймера симуляции. Симуляция тикает через `javax.swing.Timer` с интервалом `DELAY=10` мс; цикл в `World.actionPerformed` → `computeWorldTick` (тики, спавн муравьёв до `MAX_ANT_COUNT=20`, сбор еды муравьями у дома, compute сущностей, испарение феромона).
- Останов симуляции: когда еда собрана, а муравьи без еды — печать `Collected all foods: N. Stop!` и `timer.stop()`.
- Запуск без IDE: `java -cp build/classes/java/main ru.sergst.anthill.Main` (или из jar: `java -cp build/libs/anthill-1.0-SNAPSHOT.jar ru.sergst.anthill.Main`); Main-Class в манифесте отсутствует.
- `bin/` — устаревшие скомпилированные классы IDE (не исходники).
- `src/main/java/ru/sergst/anthill/entities/WorldState.java` — неотслеживаемый в git, сейчас не используется кодом.
- `World` (JPanel + Timer) можно создавать без GUI — подходит для тестов.

## Особенности кода

- Lombok: `@UtilityClass` (Util, Constants) делает поля/методы статическими; сущности аннотированы `@Getter/@Setter/@ToString`.
- Телеметрия: дамп каждые `PRINT_INTERVAL_TICKS=200` тиков, принудительный дамп при остановке; сетка регионов 8x8, окно тренда `OCCUPANCY_WINDOW=10`.
- Мир 400x400, сущности 5x5, 5 кусков еды по `MAX_ANT_COUNT * FOODS_PER_ANT_MULTIPLIER = 100` единиц.

## Соглашения

- Коммиты: на английском, Conventional Commits (например `feat(anthill): ...`).
- Docs и комментарии пишутся на русском (как README.md и текущий код); идентификаторы — на английском.

## Анализ отрисовки (матрица вместо скриншота)

- В этой среде окно приложения не рендерится: `screencapture` падает (`could not create image from display`), Java `Robot.createScreenCapture` даёт пустой экран. Поэтому скриншоты недоступны; для анализа отрисовки используется программный рендер состояния мира + текстовая матрица.
- Инструмент `tools/WorldMatrix.java` (класс `WorldMatrix`): создаёт `World`, останавливает таймер, вручную вызывает `computeWorldTick()` N раз, после каждого тика печатает матрицу 80x80 клеток по символам:
  - `#` — муравей без еды, `g` — муравей с едой
  - `h` — дом
  - `m` — кусок еды
  - `P` — ячейка из общей карты меток (`world.getMarkedAreas()`): тропы феромона.
  - пробел — пусто. Приоритет в клетке: муравей, дом, еда, тропа.
- Сборка/запуск: `javac -cp build/classes/java/main -d /tmp/tools_classes tools/WorldMatrix.java`, затем `timeout 60 java -cp /tmp/tools_classes:build/classes/java/main WorldMatrix <N>`.
- Альтернатива: `World.paint` в `BufferedImage` + `ImageIO.write` (например `/tmp/RenderWorld.java`) для PNG; анализ пикселей — Java-классами (`ImgCheck`, `ImgAscii`), без PIL.
