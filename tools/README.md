# Инструменты (tools/)

Throwaway-инструменты для симулятора муравейника (используют отладку через reflection для вызова приватного `World.computeWorldTick`).

- `RunSim.java` — запуск симуляции с ручным управлением тиками: `java -cp <classes> RunSim <ticks>`.
- `WorldMatrix.java` — печать матрицы клеток (символы: `#`/`g` муравьи, `h` дом, `m` еда, `P` тропа) для тиков `<ticks>`.
- `RenderFrames.java` — генерация PNG-кадров фаз: `frame_1` (все еды собраны), `frame_2` (чуть позже, муравьи собраны в одной точке — тик с минимальным bounding box), `frame_3` (после испарения феромона).

Сборка (после `./gradlew compileJava`):

    javac -cp build/classes/java/main -d /tmp/tools_classes tools/RunSim.java tools/WorldMatrix.java tools/RenderFrames.java

Запуск кадров (в /tmp/frames по умолчанию):

    java -cp /tmp/tools_classes:build/classes/java/main RenderFrames /tmp/frames 200 500 25000
