package ru.sergst.anthill.entities;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.ToString.Include;
import lombok.val;

import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.function.BiPredicate;

import static java.lang.Integer.MAX_VALUE;
import static java.util.Arrays.asList;
import static java.util.Comparator.comparing;
import static java.util.stream.Collectors.toList;
import static ru.sergst.anthill.Util.nextInt;
import static ru.sergst.anthill.Util.random;
import static ru.sergst.anthill.config.Constants.*;

@ToString(onlyExplicitlyIncluded = true)
@Getter
public class Ant extends Rectangle implements Entity {

    private final BiPredicate<Rectangle, Rectangle> HOME_PREDICATE = Rectangle::intersects;
    private final BiPredicate<Rectangle, Collection<Ant>> ANT_PREDICATE =
            (position, ants) -> ants.stream()
                    .filter(ant -> !ant.equals(this))
                    .anyMatch(ant -> ant.intersects(position));

    /**
     * Путь из прямоугольников пройденный муравьём от дома (последние 400 клеток, кольцевой буфер)
     */
    private Deque<Rectangle> path;
    private final World world;
    @Setter
    private boolean withFood = false;
    private final AntHome antHome;
    private final int pathLength = 1;
    @Include
    private final String antName;

    /** Направление последнего шага (в клетках: dx, dy ∈ {-1,0,1}) — инерция движения. */
    private int lastDx;
    private int lastDy;

    /** Короткая пауза у дома после разгрузки (2-8 тиков), чередование меток через тик (тропа реже — видна, но не магнит). */
    private int restTicks;
    private boolean markFlip;

    public Ant(AntHome antHome, World world) {
        super(antHome.getLocation(), antHome.getSize());
        path = new LinkedList<>();
        path.push(antHome);
        this.world = world;
        this.antHome = antHome;
        this.antName = String.valueOf(nextInt(1, MAX_VALUE));
    }

    @Override
    public void compute() {
        commitMove(planNextStep());
    }

    @Override
    public void draw(Graphics graphics) {
        graphics.setColor(withFood ? ANT_WITH_FOOD_COLOR : ANT_COLOR);
        graphics.fillRect(x, y, width, height);
    }

    /**
     * Клетки вокруг центра в кольцах радиуса rings (без самой клетки): восприятие феромона, метки у кучи, кандидаты шага.
     */
    private List<Rectangle> cellsAround(Rectangle center, int rings) {
        val result = new ArrayList<Rectangle>();
        for (int dx = -rings; dx <= rings; dx++) {
            for (int dy = -rings; dy <= rings; dy++) {
                if (dx == 0 && dy == 0) {
                    continue;
                }
                result.add(new Rectangle(center.x + dx * width, center.y + dy * height, width, height));
            }
        }
        return result;
    }

    /**
     * Соседние клетки кольца rings (шаг 5px×rings) — реальное перемещение: муравей идёт по клетке за тик, не телепортируется.
     * Разведчики бегают кольцом 2 (10px — быстрый поиск), несущие еду — кольцом 1 (5px — плавный поток домой).
     * Своя клетка и клетка «за спиной» (предыдущая позиция) исключаются по координатам — касание гранью движением не считается.
     */
    List<Rectangle> adjacentCells(boolean ignoreAnts, boolean allowHome, int rings) {
        val ownLocation = getLocation();
        val previousLocation = path.size() > 1 ? ((LinkedList<Rectangle>) path).get(1).getLocation() : path.peek().getLocation();
        return cellsAround(this, rings)
                .stream()
                .filter(cell -> !cell.getLocation().equals(ownLocation)) //не своя клетка
                .filter(cell -> !cell.getLocation().equals(previousLocation)) //не клетка «за спиной» (U-turn запрещён)
                .filter(cell -> allowHome || !cell.intersects(antHome)) //не домой (кроме разгрузки)
                .filter(cell -> ignoreAnts || ANT_PREDICATE.negate().test(cell, world.getAnts())) //не ходить по товарищам
                .filter(cell -> world.isInWorld(cell.x, cell.y))
                .collect(toList());
    }

    /**
     * Фаза намерения: клетка, куда муравей встанет следующим шагом (без перемещения).
     * Применяется после разрешения столкновений в World.
     */
    Rectangle planNextStep() {
        val currentPosition = new Rectangle(x, y, width, height);
        //отдых у дома (после разгрузки / разведчику некуда идти): стоим, тикаем отдых — колония не носится вечно
        if (!withFood && restTicks > 0) {
            restTicks--;
            return currentPosition;
        }
        if (withFood) {
            //несём еду: метим текущую клетку (тропа «к еде» домой) и идём шагом 5px к дому по жадному соседу
            markPosition(currentPosition);
            if (random.nextDouble() < 0.25) {
                return currentPosition; //с грузом медленнее: четверть тиков стоим
            }
            val homeCells = adjacentCells(false, true, 1);
            if (homeCells.isEmpty()) {
                return currentPosition;
            }
            double minHomeDistance = homeCells.stream()
                    .mapToDouble(cell -> antHome.getLocation().distance(cell.getLocation()))
                    .min()
                    .orElse(0.0);
            val bestCells = homeCells.stream()
                    .filter(cell -> antHome.getLocation().distance(cell.getLocation()) == minHomeDistance)
                    .collect(toList());
            return bestCells.get(nextInt(0, bestCells.size()));
        }
        val possibleNextPositions = adjacentCells(false, true, SMELL_RADIUS_CELLS);
        if (possibleNextPositions.isEmpty()) {
            return currentPosition; //стоим
        }
        //если рядом еда — берём её (стоим на месте)
        if (foundFood(possibleNextPositions)) {
            takeFood(currentPosition);
            return currentPosition;
        }
        //плотная кучка без еды рядом (тропа умерла, а муравьи остались тусить): тик «рассеивания» — шаг в клетку, максимально далёкую от ближайшего соседа (протискивание разрешено, один тик наложения вместо вечной кучки)
        if (!withFood && crowdDistance() < 25 && !foodNearby(60)) {
            val spreadCells = adjacentCells(true, true, SMELL_RADIUS_CELLS)
                    .stream()
                    .filter(cell -> world.isInWorld(cell.x, cell.y))
                    .collect(toList());
            if (!spreadCells.isEmpty()) {
                int maxCrowdDist = spreadCells.stream()
                        .mapToInt(cell -> (int) world.getAnts().stream()
                                .filter(ant -> !ant.equals(this))
                                .mapToDouble(ant -> ant.getLocation().distance(cell.getLocation()))
                                .min()
                                .orElse(100))
                        .max()
                        .orElse(0);
                val bestCells = spreadCells.stream()
                        .filter(cell -> (int) world.getAnts().stream()
                                .filter(ant -> !ant.equals(this))
                                .mapToDouble(ant -> ant.getLocation().distance(cell.getLocation()))
                                .min()
                                .orElse(100) == maxCrowdDist)
                        .collect(toList());
                return bestCells.get(nextInt(0, bestCells.size()));
            }
        }
        //еда уже проверена выше (foundFood). Угловое отползание расширено на всю дальнюю зону угла (≤60px от угла/края — 20px оставляло полосу 20-120px местом зависания стаи в дальних углах; у еды в 60px выключено — угловые кучи собираются): угол/край не парковка, один тик наложения вместо вечного зависания
        if (!withFood && wallDistance() <= 60 && !foodNearby(60)) {
            val escapeCells = adjacentCells(true, true, SMELL_RADIUS_CELLS)
                    .stream()
                    .filter(cell -> world.isInWorld(cell.x, cell.y))
                    .collect(toList());
            if (!escapeCells.isEmpty()) {
                int maxWallDist = escapeCells.stream()
                        .mapToInt(cell -> Math.min(Math.min(cell.x, WORLD_WIDTH - cell.x), Math.min(cell.y, WORLD_HEIGHT - cell.y)))
                        .max()
                        .orElse(0);
                val bestCells = escapeCells.stream()
                        .filter(cell -> Math.min(Math.min(cell.x, WORLD_WIDTH - cell.x), Math.min(cell.y, WORLD_HEIGHT - cell.y)) == maxWallDist)
                        .collect(toList());
                return bestCells.get(nextInt(0, bestCells.size()));
            }
        }
        //еда уже проверена выше (foundFood). Стенного отползания в планировщике больше нет — только угловое (≤20px) и пауза у дома
        if (restTicks > 0 || (antHome.getLocation().distance(getLocation()) <= ENTITY_WIDTH * 3 && random.nextDouble() < 0.04)) {
            restTicks = restTicks > 0 ? restTicks - 1 : nextInt(8, 21);
            return currentPosition;
        }
        //если рядом есть пахучий квадрат — направление рулеткой по силе феромона с инерцией (только «от дома вперёд»)
        return pickDirectionByPheromone(possibleNextPositions, currentPosition)
                .orElseGet(() -> possibleNextPositions.get(nextInt(0, possibleNextPositions.size())));
    }

    /**
     * Направление по феромону: инерция (продолжаем движение в прежнем направлении с мягким поворотом) +
     * рулетка пропорционально силе меток на клетке и на клетке «на шаг вперёд» в том же направлении (взгляд на тропу дальше 5px).
     * Клетки заметно ближе к дому, чем текущая, не рассматриваются — иначе муравей пятится по «домашней» части тропы и осциллирует.
     */
    private Optional<Rectangle> pickDirectionByPheromone(final List<Rectangle> candidates, final Rectangle currentPosition) {
        //20% тиков — случайный шаг в обход тропы (пятая часть колонии всегда в свободном поиске — размазывает по полю; не 30: при слабой тропе 30% не ходили по тропе вообще — «не хотят по феромону за едой»; тропа вблизи дома теперь сильная — 20% шума достаточно, колонна по тропе видна и ведёт)
        if (random.nextDouble() < 0.2) {
            return Optional.empty();
        }
        val weights = new HashMap<Rectangle, Integer>();
        int total = 0;
        double distanceFromHome = antHome.getLocation().distance(currentPosition.getLocation());
        for (Rectangle candidate : candidates) {
            int dx = (candidate.x - x) / width;
            int dy = (candidate.y - y) / height;
            double candidateDistance = antHome.getLocation().distance(candidate.getLocation());
            //инерция: свой шаг — 4, поворот ≤45° — 2, остальное — 1 (первый шаг — без инерции)
            int inertia = 1;
            if (lastDx != 0 || lastDy != 0) {
                int dot = dx * lastDx + dy * lastDy;
                inertia = dx == lastDx && dy == lastDy ? 4 : (dot > 0 ? 2 : 1);
            }
            //сила тропы с УЧУЯТЬ-ДАЛЬШЕ: запах с затуханием 16px и весом силы метки (smellAt) — сильный след (возвращающиеся, ~5100) чуется с ~16px, выдохшийся (255) почти вплотную; чем сильнее тропа, тем дальше её слышно (естественно, «сильнее след — дальше чуешь»). Вблизи дома (d<140px) тропа полная (log1p запаха + буст +3 + фильтр «не пятиться» ниже — марш по тропе от норки к еде виден и ведёт); дальше 140px — умеренная (log1p/3 ~2-3 + лёгкий буст +1 дальнему в 140-260px ниже): дальней колонны нет (метки редкие, 20% шума, spacing 26), но к дальним кучам по дальнему следу идут («неохотно» ушло). За 260px к еде — случайный ход + микро-еда 12px
            boolean nearHomeTrail = distanceFromHome < TRAIL_NEAR_HOME_PX;
            boolean endgame = world.getFoods().size() <= FOOD_PULL_ENDGAME_PILES;
            int trailDiv = nearHomeTrail ? 1 : (endgame ? TRAIL_FAR_DIV_ENDGAME : TRAIL_FAR_DIV);
            Rectangle ahead = new Rectangle(candidate.x + dx * width, candidate.y + dy * height, width, height);
            double smellCand = world.smellAt(candidate, SMELL_DECAY_PX);
            double smellAhead = world.isInWorld(ahead.x, ahead.y) ? world.smellAt(ahead, SMELL_DECAY_PX) : 0;
            int trail = (int) Math.log1p(smellCand) / trailDiv;
            int trailAhead = (int) Math.log1p(smellAhead) / trailDiv;
            int weight = inertia + trail + trailAhead;
            //лёгкое личное пространство (+2 в 22px без соседей — без него стая запрессовывается у дальней стены: клетки «внутрь» заняты, бронь блокирует шаги к дому, обход случаен, стая стоит у стены; это «не кучковаться», не «отталкивание от норки» — от норки ничего не отталкивает, градиент ниже наоборот тянет к дому)
            int spacingBonus = spacingPreference(candidate);
            weight += spacingBonus;
            //микро-подход к еде ≤12px (только закрыть последние ~10px до кольца взятия, не кольцо-сборщик в кучу вдали): (12-d)/4, потолок толпы 6 в 20px
            int foodNudge = foodNudge(candidate);
            weight += foodNudge;
            //градиент к дому — только сеть крайнего дрейфа (d>HOME_PULL_EXTREME_PX +HOME_PULL_EXTREME_W): в основной фазе «не убегают вдаль» держат тропа/стена/угол/spacing/дрейф-260; в эндшпиле (куч ≤FOOD_PULL_ENDGAME_PILES) extreme home-pull ВЫКЛЮЧЕН — когда осталась дальняя куча (>260px), нельзя тянуть муравьёв К дому ОТ кучи, иначе хвост застревает на десятки тысяч тиков (в эндшпиле вместо этого тропа полная на всём поле + широкое гало 96px к куче). От норки в основной фазе ничего не отталкивает (градиент тянет К дому, и то только за HOME_PULL_EXTREME_PX). Несущим еду градиент не нужен (свой жадный путь домой)
            if (!withFood && !endgame && distanceFromHome > HOME_PULL_EXTREME_PX) {
                weight += candidateDistance < distanceFromHome - 1 ? HOME_PULL_EXTREME_W : 0;
            }
            //присутствие у норки (жалоба «держатся в стороне от норки»): чистые off-trail/off-food бродяги в HOME_PULL_MIN_PX-HOME_PULL_MAX_PX тянутся к дому +3 — СЛАБО (победа только при повороте: инерция прямого шага 4 > +3; тропа и еда перевешивают — колонна к еде и сбор у куч НЕ тронуты); полоса HOME_PULL_MIN_PX-HOME_PULL_MAX_PX (не до 150: 150 оседало равновесием дрейфа в полосу 120-170 — «кучка у норки» дуга вернулась мягко после 30-150; 30-90 даёт 30-90 занято (норка живая), 90-300 свободно размазано — полосы-кучки нет); d<HOME_PULL_MIN_PX свободно (у самой норки не толпятся), d>HOME_PULL_MAX_PX свободно (размазаны)
            if (!withFood && trail == 0 && foodNudge == 0 && distanceFromHome > HOME_PULL_MIN_PX && distanceFromHome <= HOME_PULL_MAX_PX) {
                weight += candidateDistance < distanceFromHome - 1 ? 3 : 0;
            }
            //дрейф наружу — ТОЛЬКО экстремальная даль без тропы и еды (d>DRIFT_OUTWARD_MIN_PX, меток в DRIFT_MARK_PX нет, еды в DRIFT_FOOD_PX нет): +1 не даёт мельтешить в мёртвой зоне 260+ (к дальним кучам за 260 доходят и не «кучкуются в углу» — стена CORNER_FLEE_PX/угол CORNER_FLEE_PX/spacing SPACING_PX держат углы; дрейф 200 грабил рекрутов ближней тропы 140-260 → доставки падали 459→367; у тропы/еды выключено — колонны/кучки вдали нет)
            if (!withFood && distanceFromHome > DRIFT_OUTWARD_MIN_PX && !world.hasMarkNear(x, y, DRIFT_MARK_PX) && !foodNearby(DRIFT_FOOD_PX) && candidateDistance > distanceFromHome + 1) {
                weight += 1;
            }
            //отталкивание от стен в узкой полосе (≤WALL_BAND_PX, +2 — не WALL_FOOD_DISABLE_PX: WALL_FOOD_DISABLE_PX не пускало муравьёв в зону 60-100px у дальней стены, жили полосой 100-270, «не размазаны по экрану»; WALL_BAND_PX гасит колонны 15-WALL_BAND_PX (худшие на скриншоте), зона WALL_BAND_PX-100 у дальней стены живёт — доходят до 310-380px, экран размазан; выключено при еде в WALL_FOOD_DISABLE_PX: кучи в полосе WALL_BAND_PX-WALL_FOOD_DISABLE_PX у краёв собираются): шаг от ближайшей стены +2
            boolean foodNear = foodNearby(WALL_FOOD_DISABLE_PX);
            int wallDistNow = Math.min(Math.min(x, WORLD_WIDTH - x), Math.min(y, WORLD_HEIGHT - y));
            int wallDistCandidate = Math.min(Math.min(candidate.x, WORLD_WIDTH - candidate.x), Math.min(candidate.y, WORLD_HEIGHT - candidate.y));
            if (!foodNear && wallDistCandidate > wallDistNow && wallDistNow <= WALL_BAND_PX) {
                weight += 2;
            }
            //клетка ближе к дому на ≥2px по феромону не рассматривается (муравей не пятится по тропе к дому — осцилляция), но только в радиусе ~TRAIL_NEAR_HOME_PX от дома: «марш по тропе наружу» работает вблизи норки (тропа ведёт к еде в радиусе ~TRAIL_NEAR_HOME_PX); дальше TRAIL_NEAR_HOME_PX фильтр выключен — там тропа НЕ гонит вперёд (умеренная тропа/3 перевешивается домом: муравей на тропе за TRAIL_NEAR_HOME_PX разворачивается к дому, а не марширует колонной в дальний конец — жалоба «кучка вдали»). Порог 2px для шага 5px (кривой тропе латеральный шаг разрешён). Буста наружу нет в условиях — только +3/+1 ниже в радиусе TRAIL_NEAR_HOME_PX/TRAIL_FAR_PX
            if (candidateDistance < distanceFromHome - 2 && distanceFromHome < TRAIL_NEAR_HOME_PX) {
                weight = 0; //по феромону не пятимся к дому (в радиусе TRAIL_NEAR_HOME_PX)
            } else if (distanceFromHome < TRAIL_NEAR_HOME_PX && trail > 0 && candidateDistance > distanceFromHome + 1) {
                weight += 3; //в радиусе TRAIL_NEAR_HOME_PX помеченная дальше от дома тянет наружу — видимый марш по тропе к еде (полная тропа +3: «ходят по тропинке»)
            } else if (distanceFromHome >= TRAIL_NEAR_HOME_PX && distanceFromHome < TRAIL_FAR_PX && trail > 0 && candidateDistance > distanceFromHome + 1) {
                weight += 1; //за TRAIL_NEAR_HOME_PX буст +1 (не +3): лёгкое предпочтение вдоль дальнего следа к дальней куче («к дальним кучкам идут неохотно» — теперь идут по дальнему следу тонкой разреженной линией, не колонной: дальние метки редкие, 20% шума, spacing SPACING_PX, кап кучи FOOD_PULL_FAR_CAP/FOOD_PULL_FAR_PX — толстого пака вдали нет)
            }
            weights.put(candidate, weight);
            total += weight;
        }
        if (total == 0) {
            return Optional.empty();
        }
        int spin = nextInt(0, total);
        int accumulated = 0;
        for (Rectangle candidate : candidates) {
            accumulated += weights.get(candidate);
            if (accumulated > spin) {
                return Optional.of(candidate);
            }
        }
        return Optional.of(candidates.get(candidates.size() - 1));
    }

    /**
     * Клетки-кандидаты для обхода/протискивания (кольцо 1 — шаг 5px, как обычное движение несущего еду).
     */
    List<Rectangle> candidateCells(boolean ignoreAnts, boolean allowHome) {
        return adjacentCells(ignoreAnts, allowHome, 1);
    }

    /** Расстояние до ближайшей стены мира от текущей позиции (px). */
    int wallDistance() {
        return Math.min(Math.min(x, WORLD_WIDTH - x), Math.min(y, WORLD_HEIGHT - y));
    }

    /** Расстояние до ближайшего другого муравья (px), 100 — если рядом никого. */
    double crowdDistance() {
        return world.getAnts().stream()
                .filter(ant -> !ant.equals(this))
                .mapToDouble(ant -> ant.getLocation().distance(getLocation()))
                .min()
                .orElse(100);
    }

    /** Есть ли куча еды в радиусе radiusPx от текущей позиции (для решений «сходиться на кучу» vs «рассеиваться»). */
    boolean foodNearby(int radiusPx) {
        return world.getFoods().stream()
                .anyMatch(food -> food.getLocation().distance(getLocation()) <= radiusPx);
    }

    /**
     * Лёгкое личное пространство: клетка, вокруг которой в 26px нет других муравьёв, +3 (было 22/+2 — рыхлое облако активности в центре редеет сильнее; без личного пространства вовсе стая запрессовывается у дальней стены, d≈451-484 и 14 доставок — это «не кучковаться», не «от норки»).
     */
    int spacingPreference(Rectangle cell) {
        double nearestAnt = world.getAnts().stream()
                .filter(ant -> !ant.equals(this))
                .mapToDouble(ant -> ant.getLocation().distance(cell.getLocation()))
                .min()
                .orElse(100);
        return nearestAnt >= 26 ? 3 : (int) Math.max(0, (nearestAnt - 8) / 7);
    }

    /**
     * Притяжение кандидата к ближайшей куче еды в радиусе 30px, с потолком толпы: если у кучи уже ≥6 муравьёв в 30px —
     * притяжение выключено (лишние не сходятся в «кучку вдали от норки», а патрулируют; взятие вплотную (кольцо 10px) не блокируется — оно в takeFood).
     * (30-dist)/5: подход 30→10px до кольца взятия.
     */
    int foodAttraction(Rectangle cell) {
        double nearestFood = 100;
        Rectangle nearestPile = null;
        for (Rectangle food : world.getFoods()) {
            double d = food.getLocation().distance(cell.getLocation());
            if (d < nearestFood) {
                nearestFood = d;
                nearestPile = food;
            }
        }
        if (nearestFood > 30 || nearestPile == null) {
            return 0;
        }
        //потолок толпы у кучи: считаем муравьёв в 30px вокруг центра кучи
        java.awt.Point pileCenter = nearestPile.getLocation();
        long antsAtPile = world.getAnts().stream()
                .filter(ant -> !ant.equals(this))
                .filter(ant -> ant.getLocation().distance(pileCenter) <= 30)
                .count();
        if (antsAtPile >= 8) {
            //у кучи уже толпа (≥8 в 30px): дальнее кольцо (18-30px) не сходится — кучка не растёт вширь; муравей пришёл по тропе на ~15px — ближнее кольцо тянет к взятию, поток держится
            if (nearestFood > 18) {
                return 0;
            }
            return Math.max(0, (int) ((18 - nearestFood) / 4));
        }
        return Math.max(0, (int) ((30 - nearestFood) / 5));
    }

    /**
     * Микро-подход к ближайшей куче еды: у ближних куч (центр кучи ≤140px от дома) — 12px/потолок 6 (тонкое гало, не кольцо-сборщик); у дальних куч (>140px от дома) — 24px/потолок 4: дальние кучи «неохотно» посещались (тропа сильна только до 140px, за ней — случайный ход), 24px тянет с 24px к взятию при тонком гало (кап 4 — не «кучка вдали»: то было 60px-кольцо + колонна тропы; здесь локальное гало у кучи как у ближних, чуть шире). (R-d)/4. У кучи уже ≥cap муравьёв в Rpx — не сходиться (патрулировать свободно).
     */
    int foodNudge(Rectangle cell) {
        double nearestFood = 100;
        Rectangle nearestPile = null;
        for (Rectangle food : world.getFoods()) {
            double d = food.getLocation().distance(cell.getLocation());
            if (d < nearestFood) {
                nearestFood = d;
                nearestPile = food;
            }
        }
        boolean endgame = world.getFoods().size() <= FOOD_PULL_ENDGAME_PILES;
        if (nearestPile == null || (!endgame && nearestFood > 60)) {
            return 0;
        }
        //эндшпиль: когда куч осталось ≤FOOD_PULL_ENDGAME_PILES, гало у кучи широкое (24→96px) с потолком толпы 6 во внутреннем кольце 30px —
        //последняя куча (обычно дальняя, >260px, где тропа не гонит, а extreme home-pull тянет ОТ кучи) допивается за тысячи тиков, а не застревает на десятки тысяч;
        //потолок толпы во внутреннем кольце 30px (не в 96px!) — «кучка вдали не растёт вширь» сохранён, внешнее кольцо 30-96px только ведёт к куче, не собирает толпу;
        //вблизи дома (полная тропа) и при >2 кучах поведение не меняется — размазывание/«не колонна» не тронуты
        double pileDistHome = nearestPile.getLocation().distance(antHome.getLocation());
        int radius = endgame ? FOOD_PULL_ENDGAME_PX : (pileDistHome > FOOD_PULL_FAR_HOME_PX ? FOOD_PULL_FAR_PX : FOOD_PULL_NEAR_PX);
        int cap = endgame ? FOOD_PULL_ENDGAME_CAP : (pileDistHome > FOOD_PULL_FAR_HOME_PX ? FOOD_PULL_FAR_CAP : FOOD_PULL_NEAR_CAP);
        if (nearestFood > radius) {
            return 0;
        }
        //потолок толпы: в эндшпиле считаем муравьёв во внутреннем кольце 30px (кучка не растёт вширь), в основной фазе — в радиусе гало (как было)
        java.awt.Point pileCenter = nearestPile.getLocation();
        long antsAtPile = world.getAnts().stream()
                .filter(ant -> !ant.equals(this))
                .filter(ant -> ant.getLocation().distance(pileCenter) <= (endgame ? 30 : radius))
                .count();
        if (antsAtPile >= cap) {
            return 0;
        }
        return Math.max(0, (int) ((radius - nearestFood) / 4));
    }

    /**
     * Фаза применения хода: перемещение после разрешения столкновений.
     * Запоминаем направление шага (инерция); разведчики толкают клетку в путь (кольцевой буфер 400), несущие еду просто идут.
     */
    void commitMove(Rectangle target) {
        if (target.equals(this)) {
            return; //стоим: ход не применён
        }
        lastDx = (target.x - x) / width;
        lastDy = (target.y - y) / height;
        x = target.x;
        y = target.y;
        if (!withFood) {
            path.push(target);
            if (path.size() > 400) {
                path.pollLast(); //путь разведчика храним последними 400 клетками (иначе растёт без ограничения)
            }
        }
    }

    /** Разгрузка у дома: муравей снова выходит на разведку (многоразовый фуражир) */
    void resetForNewTrip() {
        withFood = false;
        restTicks = nextInt(4, 13); //короткий отдых у дома (поток: 12-30 давал −21% доставок 431→340 — простаивают в 2.6× дольше; присутствие у норки даёт полоса бродяг 30-90 +3 ниже + ~4 отдыхающих 4-12 — норка живая без потери потока)
        path.clear();
        path.push(antHome);
    }

    private void markPosition(Rectangle position) {
        //в эндшпиле (куч ≤FOOD_PULL_ENDGAME_PILES) метим каждый тик — след к последней куче (обычно дальней, где тропа тонкая и испаряется за 8с) держится жирным, пока куча не допита; в основной фазе — через тик (тропа видна, но вдвое реже — не магнит-«мотылёк на свет»)
        boolean endgame = world.getFoods().size() <= FOOD_PULL_ENDGAME_PILES;
        if (!endgame) {
            markFlip = !markFlip;
            if (!markFlip) {
                return;
            }
        }
        world.markCell(position, MARK_WEIGHT); //сетка феромона: ячейка 5px×5px, кап MAX_MARK_WEIGHT
    }

    private boolean foundFood(final List<Rectangle> possibleNextPositions) {
        return possibleNextPositions.stream()
                .anyMatch(
                        possiblePosition -> world.getFoods().stream()
                                .filter(food -> food.getFoodCount() > 0)
                                .anyMatch(food -> food.intersects(possiblePosition))
                );
    }

    /**
     * Обход столкновения (разведчик): свободная клетка кольца 1, не занятая чьим-либо ходом.
     */
    Optional<Rectangle> detour(Set<Rectangle> occupiedTargets) {
        return pickEscape(occupiedTargets, false, false);
    }

    /**
     * Дом-жадный обход (несущий еду): строго более близкая к дому свободная клетка кольца 1;
     * при её отсутствии — пусто (вызывающий решает про протискивание).
     */
    Optional<Rectangle> homeGreedyDetour(Set<Rectangle> occupiedTargets) {
        return pickEscape(occupiedTargets, true, false);
    }

    /**
     * Протискивание: все свободные клетки разобраны — муравей всё же двигается
     * (кратковременное наложение в тесноте вместо вечного стояния в пробке). Несущему еду — только прогресс к дому.
     */
    Optional<Rectangle> squeezeTarget(Set<Rectangle> occupiedTargets) {
        return pickEscape(occupiedTargets, withFood, true);
    }

    private Optional<Rectangle> pickEscape(Set<Rectangle> occupiedTargets, boolean homeGreedy, boolean ignoreAnts) {
        val freeCandidates = candidateCells(ignoreAnts, withFood)
                .stream()
                .filter(candidate -> occupiedTargets.stream().noneMatch(target -> target.intersects(candidate)))
                .collect(toList());
        if (!homeGreedy) {
            //обход разведчика: у заблокированного муравья в дальнем конце (d>120px) свободные клетки выбираются с предпочтением ближе к дому (дренаж: пак в дальнем углу/стене стекает к норке, а не стоит — «не идут к норке»/дальний комок); в ближнем поле (d≤120) обход случаен — не пакует обходом в кольцо у норки (жалоба «кучка у норки»)
            double myDistNow = antHome.getLocation().distance(getLocation());
            val homeCloserCells = freeCandidates.stream()
                    .filter(cell -> antHome.getLocation().distance(cell.getLocation()) < myDistNow)
                    .collect(toList());
            val pickFrom = myDistNow > 120 && !homeCloserCells.isEmpty() ? homeCloserCells : freeCandidates;
            return pickFrom.isEmpty()
                    ? Optional.empty()
                    : Optional.of(pickFrom.get(nextInt(0, pickFrom.size())));
        }
        //обход с сохранением прогресса к дому: строго более близкие к дому свободные клетки
        double myDistance = antHome.getLocation().distance(getLocation());
        val closerFreeCells = freeCandidates.stream()
                .filter(cell -> antHome.getLocation().distance(cell.getLocation()) < myDistance)
                .collect(toList());
        if (!closerFreeCells.isEmpty()) {
            double minDistance = closerFreeCells.stream()
                    .mapToDouble(cell -> antHome.getLocation().distance(cell.getLocation()))
                    .min()
                    .orElse(myDistance);
            val bestCells = closerFreeCells.stream()
                    .filter(cell -> antHome.getLocation().distance(cell.getLocation()) == minDistance)
                    .collect(toList());
            return Optional.of(bestCells.get(nextInt(0, bestCells.size())));
        }
        return Optional.empty();
    }

    /** Размер пути домой (для диагностики). */
    int debugPathSize() {
        return path.size();
    }

    /** Намерение следующего шага совпадает с собственной клеткой (стоим) — для диагностики. */
    boolean debugSelfIntent() {
        return planNextStep().getLocation().equals(getLocation());
    }

    /** Расстояние намерения следующего шага до дома — для диагностики. */
    double debugIntentDistance() {
        return antHome.getLocation().distance(planNextStep().getLocation());
    }

    /**
     * Поднимаем ближний кусок еды и стираем его из мира
     *
     * @param currentPosition текущая позиция
     */
    private void takeFood(Rectangle currentPosition) {
        world.getFoods()
                .stream()
                .filter(food -> cellsAround(currentPosition, SMELL_RADIUS_CELLS).stream().anyMatch(r -> r.intersects(food)))
                .findFirst()
                .ifPresent(food -> {
                    if (food.getFoodCount() > 0) {
                        food.takeOnePeace();
                        //еда взята — помечаем вокруг кучи (кольцо 2): путь к еде продолжается
                        cellsAround(food, SMELL_RADIUS_CELLS).forEach(this::markPosition);
                        withFood = true; //помечаем себя как мы с едой
                    }
                    if (food.getFoodCount() <= 0) {
                        //куча кончилась (в этом же тике её мог взять другой муравей — убираем сразу, пока поток не «дообобрал» пустую кучу в фантомную еду) — и обрываем конец тропы вокруг неё сразу, иначе муравьи сходятся по меткам к пустому месту
                        world.getFoods().remove(food);
                        world.clearMarksNear(food, SMELL_RADIUS_CELLS);
                    }
                });
    }
}
