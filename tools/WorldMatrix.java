import ru.sergst.anthill.entities.Ant;
import ru.sergst.anthill.entities.AntHome;
import ru.sergst.anthill.entities.Food;
import ru.sergst.anthill.entities.World;

import java.awt.Rectangle;
import java.lang.reflect.Method;
import java.util.Map;

public class WorldMatrix {
    public static void main(String[] args) throws Exception {
        int ticks = args.length > 0 ? Integer.parseInt(args[0]) : 10;
        World world = new World();
        world.getTimer().stop();
        Method m = World.class.getDeclaredMethod("computeWorldTick");
        m.setAccessible(true);
        for (int t = 1; t <= ticks; t++) {
            m.invoke(world);
            System.out.println("=== tick " + t + " ===");
            printMatrix(world);
        }
        System.exit(0);
    }

    private static char cellSymbol(final World world, final int cx, final int cy) {
        final Rectangle cell = new Rectangle(cx * 5, cy * 5, 5, 5);
        for (Ant ant : world.getAnts()) {
            if (ant.intersects(cell)) {
                return ant.isWithFood() ? 'g' : '#';
            }
        }
        for (AntHome home : world.getAntHomes()) {
            if (home.intersects(cell)) {
                return 'h';
            }
        }
        for (Food food : world.getFoods()) {
            if (food.intersects(cell)) {
                return 'm';
            }
        }
        for (Map.Entry<Rectangle, Integer> e : world.getMarkedAreas().entrySet()) {
            if (e.getKey().intersects(cell)) {
                return 'P';
            }
        }
        return ' ';
    }

    private static void printMatrix(final World world) {
        final int size = 80;
        for (int cy = 0; cy < size; cy++) {
            final StringBuilder sb = new StringBuilder();
            for (int cx = 0; cx < size; cx++) {
                sb.append(cellSymbol(world, cx, cy));
            }
            System.out.println(sb);
        }
    }
}
