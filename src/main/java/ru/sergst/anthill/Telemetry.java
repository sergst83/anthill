package ru.sergst.anthill;

import lombok.val;
import ru.sergst.anthill.entities.Ant;
import ru.sergst.anthill.entities.AntHome;
import ru.sergst.anthill.entities.Food;
import ru.sergst.anthill.entities.World;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import ru.sergst.anthill.config.Constants;

/**
 * Периодическая телеметрия состояния мира для отладки (вывод в stdout).
 *
 * <p>Дамп выводится раз в {@link #PRINT_INTERVAL_TICKS} тиков (1 тик = 10 мс).
 * Принудительный дамп — {@link #dump(World, int)}, например финальное состояние
 * при остановке симуляции.</p>
 *
 * <p>Значение {@code PRINT_INTERVAL_TICKS <= 0} отключает вывод.</p>
 *
 * <p>Помимо мгновенного среза ведётся окно последних дампов (минимум/максимум/среднее
 * максимальной занятости региона) — {@link #recentMaxima} — для детекта застрявшего
 * скопления, которое одиночным срезом легко пропустить.</p>
 */
public final class Telemetry {

    /** Разница тиков между выводами. */
    public static final int PRINT_INTERVAL_TICKS = 200;

    /** Размер сетки регионов мира для гистограмм (bucket = WORLD_WIDTH / REGIONS). */
    public static final int WORLD_REGIONS = 8;

    private int nextPrintTick = PRINT_INTERVAL_TICKS;

    /** Максимумы занятости региона по последним дампам (для тренда и персистентного кластера). */
    private final List<int[]> recentMaxima = new ArrayList<>();

    public Telemetry() {
    }

    public void observe(World world, int tick) {
        if (PRINT_INTERVAL_TICKS <= 0) {
            return;
        }
        if (tick < nextPrintTick) {
            return;
        }
        dump(world, tick);
        nextPrintTick = tick + PRINT_INTERVAL_TICKS;
    }

    /** Принудительный дамп (например, финальное состояние при остановке). */
    public void dump(World world, int tick) {
        if (PRINT_INTERVAL_TICKS <= 0) {
            return;
        }
        nextPrintTick = tick + PRINT_INTERVAL_TICKS;

        val ants = world.getAnts();
        val foods = world.getFoods();
        val homes = world.getAntHomes();
        val marked = world.getMarkedAreas();

        int foodUnits = foods.stream().mapToInt(Food::getFoodCount).sum();
        int foodPiles = foods.size();
        int withFood = (int) ants.stream().filter(Ant::isWithFood).count();
        int markSum = marked.values().stream().mapToInt(Integer::intValue).sum();
        int markCount = marked.size();
        int markAvg = markCount == 0 ? 0 : markSum / markCount;
        int markMin = markCount == 0 ? 0 : marked.values().stream().mapToInt(Integer::intValue).min().orElse(0);
        int markMax = markCount == 0 ? 0 : marked.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        final int regions = WORLD_REGIONS;
        final int bucketSize = Constants.WORLD_WIDTH / regions;

        System.out.printf("== TICK=%d RUN=%b ANT=%d FOOD_PILES=%d FOOD_UNITS=%d COLLECTED=%d MARKED=%d MARK_SUM=%d MARK_AVG=%d MARK_MIN=%d MARK_MAX=%d WITH_FOOD=%d ==\n",
                tick, world.getTimer().isRunning(), ants.size(), foodPiles, foodUnits,
                world.getCollectedFoods(), markCount, markSum, markAvg, markMin, markMax, withFood);

        printRegionGrid("ANTS_REGION (" + regions + "x" + regions + ", bucket " + bucketSize + "):",
                regionGrid(ants.stream().map(a -> (Rectangle) a).collect(Collectors.toList()), bucketSize, regions));

        printRegionGrid("MARK_REGION (" + regions + "x" + regions + ", bucket " + bucketSize + "):",
                regionGrid(new ArrayList<>(marked.keySet()), bucketSize, regions));

        int[] occ = occupancyCounts(ants.stream().map(a -> (Rectangle) a).collect(Collectors.toList()), bucketSize, regions);
        recentMaxima.add(occ);
        if (recentMaxima.size() > Constants.OCCUPANCY_WINDOW) {
            recentMaxima.remove(0);
        }

        printOccupancyTrend(regions, bucketSize);
        printRegionGrid("FOOD_REGION (" + regions + "x" + regions + ", bucket " + bucketSize + "):",
                regionGrid(foods.stream().map(f -> (Rectangle) f).collect(Collectors.toList()), bucketSize, regions));
        printHomeDist(ants, homes, bucketSize);

        System.out.print("ANTS: ");
        ants.stream()
                .map(a -> String.format("%s@(%d,%d)%s",
                        a.getAntName(), (int) a.getX(), (int) a.getY(), a.isWithFood() ? "F" : ""))
                .forEach(System.out::print);
        System.out.println();

        System.out.print("FOODS: ");
        foods.stream()
                .map(f -> String.format("(%d,%d):%d", (int) f.getX(), (int) f.getY(), f.getFoodCount()))
                .forEach(System.out::print);
        System.out.println();

        System.out.print("HOME: ");
        homes.stream()
                .map(h -> String.format("(%d,%d)", (int) h.getX(), (int) h.getY()))
                .forEach(System.out::print);
        System.out.println();
    }

    /**
     * Сырой массив счётчиков занятости регионов (без форматирования).
     * Используется и для гистограмм, и для расчёта тренда.
     */
    private int[] occupancyCounts(List<? extends Rectangle> items, int bucketSize, int regions) {
        int total = regions * regions;
        int[] counts = new int[total];
        for (Rectangle r : items) {
            int bx = r.x / bucketSize;
            int by = r.y / bucketSize;
            if (bx < 0 || bx >= regions || by < 0 || by >= regions) {
                continue;
            }
            counts[by * regions + bx]++;
        }
        return counts;
    }

    private List<String> regionGrid(List<? extends Rectangle> items, int bucketSize, int regions) {
        int[] counts = occupancyCounts(items, bucketSize, regions);
        List<String> rows = new ArrayList<>();
        for (int by = 0; by < regions; by++) {
            StringBuilder sb = new StringBuilder();
            for (int bx = 0; bx < regions; bx++) {
                sb.append(String.format("%3d", counts[by * regions + bx]));
            }
            rows.add(sb.toString());
        }
        return rows;
    }

    private void printRegionGrid(String label, List<String> rows) {
        System.out.println(label);
        rows.forEach(r -> System.out.println("   " + r));
    }

    /**
     * Тренд занятости регионов по последним {@link Constants#OCCUPANCY_WINDOW} дампам:
     * min/max/среднее максимума по дампам (не одиночный срез), текущая горячая точка
     * и признак персистентного скопления (точка стабильно топовая в окне).
     */
    private void printOccupancyTrend(int regions, int bucketSize) {
        int[] occ = recentMaxima.isEmpty() ? null : recentMaxima.get(recentMaxima.size() - 1);
        if (occ == null || occ.length == 0) {
            System.out.println("OCCUPANCY_TREND window=" + Constants.OCCUPANCY_WINDOW
                    + " curMax=0 winMax=0 winMin=0 winAvg=0 hot=(-1,-1)=0 persisted=false");
            return;
        }
        int curMax = Arrays.stream(occ).max().orElse(0);
        int hot = argmax(occ);
        if (curMax == 0) {
            System.out.println("OCCUPANCY_TREND window=" + Constants.OCCUPANCY_WINDOW
                    + " curMax=0 (муравьёв нет) winMax=0 winMin=0 winAvg=0 hot=(-1,-1)=0 persisted=false");
            return;
        }
        int winMax = recentMaxima.stream().mapToInt(arr -> arr.length == 0 ? 0 : Arrays.stream(arr).max().orElse(0)).max().orElse(0);
        int winMin = recentMaxima.stream().mapToInt(arr -> arr.length == 0 ? 0 : Arrays.stream(arr).min().orElse(0)).min().orElse(0);
        int winSum = recentMaxima.stream().mapToInt(arr -> arr.length == 0 ? 0 : Arrays.stream(arr).sum()).sum();
        int winAvg = recentMaxima.size() == 0 ? 0 : winSum / recentMaxima.size();
        int persisted = 0;
        for (int[] arr : recentMaxima) {
            if (argmax(arr) == hot) {
                persisted++;
            }
        }
        double frac = recentMaxima.size() == 0 ? 0.0 : (double) persisted / recentMaxima.size();
        System.out.printf("OCCUPANCY_TREND window=%d curMax=%d winMax=%d winMin=%d winAvg=%d hot=(%d,%d)=%d persisted=%b (%.0f%%)\n",
                Constants.OCCUPANCY_WINDOW, curMax, winMax, winMin, winAvg,
                hot / regions, hot % regions, occ[hot], frac >= 0.6, frac * 100);
    }

    /**
     * Индикатор «далеко от дома vs рядом с домом»: доля муравьёв в радиусе
     * {@link Constants#HOME_RADIUS_CELLS} клеток от норки.
     */
    private void printHomeDist(Collection<Ant> ants, List<AntHome> homes, int bucketSize) {
        int homeRadiusPx = Constants.HOME_RADIUS_CELLS * bucketSize;
        if (homes.isEmpty()) {
            System.out.printf("HOME_DIST radiusPx=%d near=0 far=0 (no home)\n", homeRadiusPx);
            return;
        }
        Rectangle home = homes.get(0);
        long near = ants.stream()
                .filter(a -> Math.hypot(a.getCenterX() - home.getCenterX(), a.getCenterY() - home.getCenterY()) <= homeRadiusPx)
                .count();
        long far = (long) ants.size() - near;
        double nearFrac = ants.size() == 0 ? 0.0 : (double) near / ants.size();
        System.out.printf("HOME_DIST radiusPx=%d near=%d far=%d nearFrac=%.2f\n", homeRadiusPx, near, far, nearFrac);
    }

    private static int argmax(int[] a) {
        int best = -1;
        int bi = -1;
        for (int i = 0; i < a.length; i++) {
            if (bi < 0 || a[i] > best) {
                best = a[i];
                bi = i;
            }
        }
        return bi;
    }
}
