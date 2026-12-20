# anthill
Симулятор муравейника (Java 17, Gradle, Swing).

## Сборка и запуск
- Требуется JDK 17 (например, `axiomjdk-17.0.18`); перед `./gradlew` выставить `JAVA_HOME`.
- Команды: `./gradlew build` (сборка + jar + test/check), `./gradlew compileJava`, `./gradlew clean`.
- Запуск без IDE: `java -cp build/classes/java/main ru.sergst.anthill.Main` (или из jar).

## Возможности
- Симуляция тиков через `javax.swing.Timer` (интервал `DELAY=10` мс); муравьи, дом, еда, тропы феромона.
- Кнопка «Pause»/«Resume» в главном окне (нижняя панель) — стоп/старт симуляции.
- Телеметрия: дамп каждые `PRINT_INTERVAL_TICKS=200` тиков, принудительный дамп при остановке.
- Остановка: когда собрана вся еда, а муравьи без еды — `Collected all foods: N. Stop!`.

## Инструменты (tools/)
- `RunSim`, `WorldMatrix`, `RenderFrames` — headless-утилиты для симуляции и анализа отрисовки; подробности — `tools/README.md` и `AGENTS.md`.
