package ru.sergst.anthill.entities;

import lombok.Getter;
import lombok.val;
import ru.sergst.anthill.Telemetry;

import javax.swing.Timer;
import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.*;

import static ru.sergst.anthill.Util.getRandomPont;
import static ru.sergst.anthill.Util.nextInt;
import static ru.sergst.anthill.Util.random;
import static ru.sergst.anthill.config.Constants.*;

@Getter
public class World extends JPanel implements ActionListener {

    private final Timer timer = new Timer(DELAY, this);

    private final Set<Food> foods = new HashSet<>();
    private final Set<Ant> ants = new HashSet<>();
    private final List<AntHome> antHomes = new ArrayList<>();

    /**
     * Сетка феромона 80×80 (мир 400×400, клетка 5px): ячейка = сумма силы меток в ней (кап MAX_MARK_WEIGHT).
     * Заменила HashMap<Rectangle,Integer>: smellAt/испарение/очистка были O(метки) с sqrt на каждый кандидат — хотспот при тысячах меток;
     * запах теперь O(49 ячеек) по сетке с затуханием, испарение — один проход 6400 ячеек без копии entrySet.
     * Визуал идентичен (метки — клетки 5px на 5px-сетке мира), поведение запаха эквивалентно (та же сумма сил в ячейке, тот же кап, то же затухание по дистанции 16px от центра клетки).
     */
    private final int[][] markGrid = new int[MARK_GRID_COLS][MARK_GRID_ROWS];

    /** Тихий режим (RunSim/тесты): без построчного шума «brought food»/«came out» в логе — STAT/Final остаются. */
    public static boolean quiet = false;

    private int collectedFoods = 0;
    private int tick = 0;
    private int lastCollectedTick = 0;

    /** Сила сигнала рекрутинга: растёт на возвратах с едой, затухает каждый тик. */
    private double recruitment = 0;

    /** Отладочный счётчик: сколько муравьёв заблокировано столкновением в последнем тике. */
    public int debugBlockedLastTick = 0;

    /** Отладочный счётчик: сколько заблокированных получили обход/протискивание в последнем тике. */
    public int debugEscapedLastTick = 0;

    /** Отладочный счётчик: сколько муравьёв реально сдвинулось в последнем тике. */
    public int debugMovedLastTick = 0;

    /** Отладочный счётчик: сколько несущих еду сдвинулось в последнем тике. */
    public int debugWithFoodMovedLastTick = 0;

    /** Отладочный счётчик: сколько несущих еду в последнем тике были в 10px от дома (должны разгружаться). */
    public int debugWithFoodNearHomeLastTick = 0;

    /** Отладочный счётчик: сколько муравьёв разгружено в последнем тике. */
    public int debugUnloadedLastTick = 0;

    /** Отладочный счётчик: сколько муравьёв стоит на клетке дома в начале тика. */
    public int debugOnHomeLastTick = 0;

    /** Отладочный снимок первых муравьёв (withFood, dist, pathSize, intent-сам-на-себе). */
    public String debugSnapshot() {
        val home = getAntHome();
        val firstAnts = ants.stream().limit(3).map(ant -> String.format("ant wf=%b d=%.0f intentD=%.0f path=%d selfIntent=%b",
                        ant.isWithFood(),
                        ant.getLocation().distance(home.getLocation()),
                        ant.debugIntentDistance(),
                        ant.debugPathSize(),
                        ant.debugSelfIntent()))
                .collect(java.util.stream.Collectors.joining(" | "));
        return "SNAP " + firstAnts;
    }

    private final Telemetry telemetry = new Telemetry();

    private long lastPheromoneNanos = System.nanoTime();

    public World() {
        init();

        timer.start();
    }

    private void init() {
        setPreferredSize(new Dimension(WORLD_WIDTH, WORLD_HEIGHT));
        setFocusable(true);

        initAntHome();
        for (int i = 0; i < FOOD_POINTS_COUNT; i++) {
            initFood();
        }
        initNewAnt();
    }

    private void initAntHome() {
        //создаем муравейник
        antHomes.add(new AntHome(getRandomPont(), ENTITY_DIMENSION));
    }

    private void initFood() {
        val point = getRandomPont();
        Food food;
        do {
            food = new Food(point, ENTITY_DIMENSION);
        } while (isEntitiesIntersects(food));
        for (int i = 0; i < MAX_ANT_COUNT * FOODS_PER_ANT_MULTIPLIER; i++) {
            foods.add(food);
        }
    }

    private boolean isEntitiesIntersects(final Entity entity) {
        return foods.stream().anyMatch(food -> food.intersects((Rectangle2D) entity))
                || antHomes.stream().anyMatch(antHome -> antHome.intersects((Rectangle2D) entity))
                || ants.stream().anyMatch(ant -> ant.intersects((Rectangle2D) entity));
    }

    private void computeWorldTick() {
        tick++;
        recruitment *= (1 - RECRUIT_DECAY_PER_TICK);
        if (!foods.isEmpty() && ants.size() < MAX_ANT_COUNT && random.nextDouble() < recruitSpawnChance()) {
            initNewAnt();
        }

        //получаем список муравьев возле норки с едой (касание клетки дома тоже считается «дома» — разгрузка)
        val antsToUnload = ants.stream()
                .filter(ant -> ant.intersects(getAntHome()) || ant.getLocation().distance(getAntHome().getLocation()) <= ENTITY_WIDTH)
                .filter(Ant::isWithFood)
                .peek(ant -> System.out.printf("%s brought food\n", ant))
                .toList();
        debugOnHomeLastTick = (int) ants.stream().filter(ant -> ant.intersects(getAntHome())).count();
        debugUnloadedLastTick = antsToUnload.size();
        //разгружаем муравьев у дома и отправляем их на новую ходку
        antsToUnload.forEach(Ant::resetForNewTrip);
        incrementCollectedFood(antsToUnload.size());
        recruitment += antsToUnload.size();

        //фаза намерения: каждый муравей выбирает клетку следующего шага без перемещения
        val antList = new ArrayList<>(ants);
        val intents = new IdentityHashMap<Ant, Rectangle>();
        antList.forEach(ant -> intents.put(ant, ant.planNextStep()));

        //разрешение столкновений: одна клетка — один муравей за тик (бронь: первый, кто нацелился, проходит, остальные ждут);
        //стартовые клетки всех муравьёв заняты весь тик (нельзя вставать на занятую клетку и нельзя меняться клетками — проход насквозь).
        //несущие еду при конфликте стоят и сохраняют путь домой (пробуют клетку следующим тиком); обход/протискивание — только разведчикам.
        val blocked = new HashSet<Ant>();
        val reservedCells = new HashSet<Rectangle>();
        for (int i = 0; i < antList.size(); i++) {
            for (int j = i + 1; j < antList.size(); j++) {
                Ant first = antList.get(i);
                Ant second = antList.get(j);
                Rectangle intentFirst = intents.get(first);
                Rectangle intentSecond = intents.get(second);
                if (intentFirst.intersects(second) && intentSecond.intersects(first)) {
                    blocked.add(first); //обмен клетками — оба стоят (проход насквозь запрещён)
                    blocked.add(second);
                }
            }
        }
        for (Ant ant : antList) {
            Rectangle intent = intents.get(ant);
            //несущий еду муравей рядом с домом (≤3 клетки) всегда проходит: прогресс к дому и разгрузка важнее пробки —
            //наложение у дома допустимо (разгрузка по расстоянию), иначе узел в кольце 10-15px стоит вечно
            boolean nearHomeWithFood = ant.isWithFood()
                    && ant.getLocation().distance(getAntHome().getLocation()) <= ENTITY_WIDTH * 3;
            if (!nearHomeWithFood && reservedCells.stream().anyMatch(cell -> cell.intersects(intent))) {
                blocked.add(ant); //клетка уже занята чьим-то ходом — ждём следующий тик
            } else {
                reservedCells.add(intent);
            }
        }
        //разведчики, стоящие на месте (намерение — собственная клетка: все кандидаты заняты), тоже идут в обход —
        //иначе взаимный ступор в плотной стае (никто не reservation-конфликт, но и двинуться не может) не рассасывается
        antList.stream()
                .filter(ant -> !ant.isWithFood())
                .filter(ant -> !blocked.contains(ant))
                .filter(ant -> intents.get(ant).getLocation().equals(ant.getLocation()))
                .forEach(blocked::add);
        debugBlockedLastTick = blocked.size();
        //счётчик несущих еду рядом с домом (в 10px) — должны разгружаться в этом/следующем тике
        debugWithFoodNearHomeLastTick = (int) ants.stream().filter(Ant::isWithFood)
                .filter(ant -> ant.getLocation().distance(getAntHome().getLocation()) <= ENTITY_WIDTH * 2)
                .count();
        //второй шанс для заблокированных: несущие еду — дом-жадный обход (только прогресс к дому, у дома — протискивание),
        //разведчики — случайный обход; иначе краткое наложение вместо вечной пробки
        val occupiedTargets = new HashSet<>(reservedCells);
        antList.forEach(ant -> {
            if (!blocked.contains(ant)) {
                return;
            }
            if (ant.isWithFood()) {
                //несущий еду всегда делает шаг ближе к дому (обход или протискивание у дома) — никогда не стоит в кольце
                Optional<Rectangle> escape = ant.homeGreedyDetour(occupiedTargets);
                if (escape.isEmpty()) {
                    escape = ant.squeezeTarget(occupiedTargets);
                }
                escape.ifPresent(target -> {
                    intents.put(ant, target);
                    blocked.remove(ant);
                    reservedCells.add(target);
                    occupiedTargets.add(target);
                    debugEscapedLastTick++;
                });
            } else {
                ant.detour(occupiedTargets).ifPresentOrElse(target -> {
                    intents.put(ant, target);
                    blocked.remove(ant);
                    reservedCells.add(target);
                    occupiedTargets.add(target);
                    debugEscapedLastTick++;
                }, () -> ant.squeezeTarget(occupiedTargets).ifPresent(target -> {
                    intents.put(ant, target);
                    blocked.remove(ant);
                    reservedCells.add(target);
                    occupiedTargets.add(target);
                    debugEscapedLastTick++;
                }));
            }
        });
        //фаза применения: ход выполняется только у муравьёв без конфликта
        antList.forEach(ant -> {
            if (!blocked.contains(ant)) {
                int beforeX = ant.x;
                int beforeY = ant.y;
                ant.commitMove(intents.get(ant));
                if (ant.x != beforeX || ant.y != beforeY) {
                    debugMovedLastTick++;
                    if (ant.isWithFood()) {
                        debugWithFoodMovedLastTick++;
                    }
                }
            }
        });

        foods.forEach(Entity::compute);
        antHomes.forEach(Entity::compute);

        pheromoneEvaporation();
    }

    /**
     * Испарение феромона: привязано к реальному времени (полураспад PHEROMONE_HALF_LIFE_SECONDS),
     * а не к числу тиков — тропа живёт минуты независимо от скорости тиков.
     */
    private void pheromoneEvaporation() {
        long now = System.nanoTime();
        double dtSeconds = (now - lastPheromoneNanos) / 1_000_000_000.0;
        lastPheromoneNanos = now;
        if (dtSeconds <= 0) {
            return;
        }
        double factor = Math.pow(0.5, dtSeconds / PHEROMONE_HALF_LIFE_SECONDS);
        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                if (markGrid[gx][gy] > 0) {
                    markGrid[gx][gy] = (int) Math.floor(markGrid[gx][gy] * factor); //ячейка 0 = «всё испарилось»: markCount/paint пропускают, без копии entrySet
                }
            }
        }
    }

    /** Сила запаха в клетке с затуханием по дистанции (16px, вес силы метки): суммирует ячейки сетки в радиусе (O(49), не O(метки)). Сильный след чуется дальше, выдохшийся — вплотную. */
    public int smellAt(Rectangle cell, double radiusPx) {
        int gx0 = Math.min(MARK_GRID_COLS - 1, Math.max(0, cell.x / ENTITY_WIDTH));
        int gy0 = Math.min(MARK_GRID_ROWS - 1, Math.max(0, cell.y / ENTITY_HEIGHT));
        int r = (int) Math.ceil(radiusPx / ENTITY_WIDTH);
        double sum = 0;
        for (int gx = Math.max(0, gx0 - r); gx <= Math.min(MARK_GRID_COLS - 1, gx0 + r); gx++) {
            for (int gy = Math.max(0, gy0 - r); gy <= Math.min(MARK_GRID_ROWS - 1, gy0 + r); gy++) {
                if (markGrid[gx][gy] <= 0) {
                    continue;
                }
                double dpx = Math.hypot((gx - gx0) * ENTITY_WIDTH, (gy - gy0) * ENTITY_HEIGHT);
                if (dpx <= radiusPx) {
                    sum += markGrid[gx][gy] * (1.0 - dpx / radiusPx);
                }
            }
        }
        return (int) sum;
    }

    /** Число занятых ячеек сетки феромона (для STAT/тестов вместо markedAreas.size()). */
    public int markCount() {
        int count = 0;
        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                if (markGrid[gx][gy] > 0) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Сумма силы всех ячеек сетки феромона (для STAT/телеметрии вместо markedAreas.values().sum()). */
    public int markSum() {
        int sum = 0;
        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                sum += markGrid[gx][gy];
            }
        }
        return sum;
    }

    /** Минимальная сила занятой ячейки сетки феромона (0 если пусто; для телеметрии). */
    public int markMin() {
        int min = Integer.MAX_VALUE;
        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                if (markGrid[gx][gy] > 0 && markGrid[gx][gy] < min) {
                    min = markGrid[gx][gy];
                }
            }
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    /** Максимальная сила занятой ячейки сетки феромона (0 если пусто; для телеметрии). */
    public int markMax() {
        int max = 0;
        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                if (markGrid[gx][gy] > max) {
                    max = markGrid[gx][gy];
                }
            }
        }
        return max;
    }

    /** Занятые ячейки сетки феромона как прямоугольники (для регионной сетки телеметрии вместо markedAreas.keySet()). */
    public List<Rectangle> markedCells() {
        val cells = new ArrayList<Rectangle>();
        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                if (markGrid[gx][gy] > 0) {
                    cells.add(new Rectangle(gx * ENTITY_WIDTH, gy * ENTITY_HEIGHT, ENTITY_WIDTH, ENTITY_HEIGHT));
                }
            }
        }
        return cells;
    }

    /** Сила метки в ячейке сетки по её координатам (для текстовой матрицы tools/WorldMatrix). */
    public int markAt(int gx, int gy) {
        if (gx < 0 || gx >= MARK_GRID_COLS || gy < 0 || gy >= MARK_GRID_ROWS) {
            return 0;
        }
        return markGrid[gx][gy];
    }

    /** Есть ли хоть одна метка в радиусе radiusPx от точки (x,y) — «у тропы» для дрейфа/решений (по сетке, O(49)). */
    public boolean hasMarkNear(int x, int y, double radiusPx) {
        int gx0 = Math.min(MARK_GRID_COLS - 1, Math.max(0, x / ENTITY_WIDTH));
        int gy0 = Math.min(MARK_GRID_ROWS - 1, Math.max(0, y / ENTITY_HEIGHT));
        int r = (int) Math.ceil(radiusPx / ENTITY_WIDTH);
        for (int gx = Math.max(0, gx0 - r); gx <= Math.min(MARK_GRID_COLS - 1, gx0 + r); gx++) {
            for (int gy = Math.max(0, gy0 - r); gy <= Math.min(MARK_GRID_ROWS - 1, gy0 + r); gy++) {
                if (markGrid[gx][gy] <= 0) {
                    continue;
                }
                double dpx = Math.hypot((gx - gx0) * ENTITY_WIDTH, (gy - gy0) * ENTITY_HEIGHT);
                if (dpx <= radiusPx) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Кладёт/подкрепляет метку в ячейку сетки (кап MAX_MARK_WEIGHT, как раньше в markedAreas). */
    public void markCell(Rectangle position, int mark) {
        int gx = Math.min(MARK_GRID_COLS - 1, Math.max(0, position.x / ENTITY_WIDTH));
        int gy = Math.min(MARK_GRID_ROWS - 1, Math.max(0, position.y / ENTITY_HEIGHT));
        markGrid[gx][gy] = Math.min(MAX_MARK_WEIGHT, markGrid[gx][gy] + mark);
    }

    /** Один тик симуляции (публичная обёртка для headless-прогонов/тестов; таймер GUI вызывает то же самое). */
    public void tick() {
        computeWorldTick();
    }

    /** Сметает метки феромона вокруг клетки (конец тропы у кучи еды: при исчерпании кучи тропа обрывается сразу). */
    public void clearMarksNear(Rectangle center, int rings) {
        int gx0 = Math.min(MARK_GRID_COLS - 1, Math.max(0, center.x / ENTITY_WIDTH));
        int gy0 = Math.min(MARK_GRID_ROWS - 1, Math.max(0, center.y / ENTITY_HEIGHT));
        for (int dx = -rings; dx <= rings; dx++) {
            for (int dy = -rings; dy <= rings; dy++) {
                int gx = gx0 + dx;
                int gy = gy0 + dy;
                if (gx >= 0 && gx < MARK_GRID_COLS && gy >= 0 && gy < MARK_GRID_ROWS) {
                    markGrid[gx][gy] = 0;
                }
            }
        }
    }

    private void incrementCollectedFood(final int foodCount) {
        if (foodCount > 0) {
            collectedFoods += foodCount;
            lastCollectedTick = tick;
            System.out.println("Collected foods: " + collectedFoods);
        }
    }

    /**
     * Вероятность выхода нового фуражира: базовая + вклад сигнала рекрутинга
     * (недавние возвраты с едой), потолок RECRUIT_MAX_P.
     */
    private double recruitSpawnChance() {
        return Math.min(RECRUIT_MAX_P, RECRUIT_BASE_P + RECRUIT_SCALE * recruitment);
    }

    private void initNewAnt() {
        Ant newAnt = spawnAroundHome();
        ants.add(newAnt);
        System.out.printf("%s came out of the burrow\n", newAnt);
    }

    /**
     * Спавн веером вокруг дома: муравьи не встают одной кучей в клетке дома (иначе узел встаёт пробкой).
     * Кольца шире (до 8 — 40px веер: стартовые точки разносятся по полю с тика 0, норка не «комок с тика 0», размазывание по экрану с самого старта).
     */
    private Ant spawnAroundHome() {
        val home = getAntHome();
        for (int attempt = 0; attempt < 64; attempt++) {
            val candidate = new Rectangle(
                    home.x + nextInt(-8, 9) * ENTITY_WIDTH,
                    home.y + nextInt(-8, 9) * ENTITY_HEIGHT,
                    ENTITY_WIDTH,
                    ENTITY_HEIGHT
            );
            if (!isInWorld(candidate.x, candidate.y)
                    || candidate.intersects(home)
                    || ants.stream().anyMatch(ant -> ant.intersects(candidate))
                    || foods.stream().anyMatch(food -> food.intersects(candidate))) {
                continue;
            }
            val newAnt = new Ant(home, this);
            newAnt.setLocation(candidate.x, candidate.y);
            return newAnt;
        }
        return new Ant(home, this);
    }

    private AntHome getAntHome() {
        return antHomes.get(0);
    }

    @Override
    public void paint(final Graphics graphics) {
        graphics.clearRect(0, 0, WORLD_WIDTH, WORLD_HEIGHT);
        graphics.setColor(BACKGROUND_COLOR);
        graphics.fillRect(0, 0, WORLD_WIDTH, WORLD_HEIGHT);

        for (int gx = 0; gx < MARK_GRID_COLS; gx++) {
            for (int gy = 0; gy < MARK_GRID_ROWS; gy++) {
                int brightness = markGrid[gx][gy];
                if (brightness > 0) {
                    graphics.setColor(calcMarkedRectangleColor(brightness));
                    graphics.fillRect(gx * ENTITY_WIDTH, gy * ENTITY_HEIGHT, ENTITY_WIDTH, ENTITY_HEIGHT);
                }
            }
        }

        ants.forEach(entity -> entity.draw(graphics));
        foods.forEach(entity -> entity.draw(graphics));
        antHomes.forEach(entity -> entity.draw(graphics));
    }

    /**
     * Вычисление цвета, помеченной феромоном, ячейки
     *
     * @param brightness яркость компонента
     * @return цвет
     */
    private Color calcMarkedRectangleColor(final int brightness) {
        int blue = 200 - (255 * brightness) / MAX_MARK_WEIGHT;
        if (blue > 255) {
            blue = 255;
        } else if (blue < 0) {
            blue = 0;
        }

        return new Color(255, 255, blue); //градации желтого
    }

    public boolean isInWorld(final int x, final int y) {
        return x > 0 && x < WORLD_WIDTH && y > 0 && y < WORLD_HEIGHT;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        computeWorldTick();
        repaint();
        telemetry.observe(this, tick);

        if (foods.isEmpty()
                && ants.stream().noneMatch(Ant::isWithFood)
                && tick - lastCollectedTick >= STOP_GRACE_TICKS) {
            System.out.printf("Collected all foods: %s. Stop!\n", collectedFoods);
            telemetry.dump(this, tick);
            timer.stop();
        }
    }
}
