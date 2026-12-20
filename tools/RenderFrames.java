import ru.sergst.anthill.entities.Ant;
import ru.sergst.anthill.entities.World;
import ru.sergst.anthill.config.Constants;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;
import java.util.Set;

/**
 * Генератор PNG-кадров симуляции муравейника.
 *
 * Фреймы:
 *   frame_1 - все еды собраны (остаточные куски удалены);
 *   frame_2 - чуть позже, муравьи собраны в одной точке (минимальный bounding box);
 *   frame_3 - после испарения феромона (метки исчезли).
 *
 * Рендер идет через World.paint с цветами приложения.
 */
public class RenderFrames {
    public static void main(String[] args) throws Exception {
        String outputDir = args.length > 0 ? args[0] : "/tmp/frames";
        int preTicks = args.length > 1 ? Integer.parseInt(args[1]) : 200;
        int frame2MaxTicks = args.length > 2 ? Integer.parseInt(args[2]) : 500;
        int frame3MaxTicks = args.length > 3 ? Integer.parseInt(args[3]) : 25000;

        World world = new World();
        world.getTimer().stop();
        Method computeWorldTick = World.class.getDeclaredMethod("computeWorldTick");
        computeWorldTick.setAccessible(true);

        // Прогон до нескольких тиков, чтобы мир успел эволюционировать.
        for (int i = 0; i < preTicks; i++) {
            computeWorldTick.invoke(world);
        }

        // Все еды собраны: удаляем оставшиеся куски еды.
        world.getFoods().clear();
        saveFrame(world, outputDir + "/frame_1.png");

        // Кадр 2: чуть позже, когда муравьи собраны в одной точке
        // (тик с минимальным bounding box антилокаций).
        int bestMaxDim = Integer.MAX_VALUE;
        int ticksAfterFrame1 = 0;
        boolean frame2Saved = false;
        while (!frame2Saved && ticksAfterFrame1 < frame2MaxTicks) {
            computeWorldTick.invoke(world);
            ticksAfterFrame1++;
            int maxDim = maxAntBBoxDim(world);
            if (maxDim < bestMaxDim) {
                bestMaxDim = maxDim;
                saveFrame(world, outputDir + "/frame_2.png");
                frame2Saved = true;
            }
        }
        if (!frame2Saved) {
            throw new IllegalStateException("No frame_2 captured within " + frame2MaxTicks + " ticks");
        }

        // Кадр 3: первый тик, когда метки феромона испарились,
        // либо тик frame2MaxTicks после frame_1.
        boolean frame3Saved = false;
        while (!frame3Saved) {
            if (world.getMarkedAreas().isEmpty()) {
                saveFrame(world, outputDir + "/frame_3.png");
                frame3Saved = true;
                break;
            }
            if (ticksAfterFrame1 >= frame3MaxTicks) {
                saveFrame(world, outputDir + "/frame_3.png");
                frame3Saved = true;
                break;
            }
            computeWorldTick.invoke(world);
            ticksAfterFrame1++;
        }
    }

    /**
     * Максимальный размер bounding box позиций муравьёв (в px).
     */
    private static int maxAntBBoxDim(World world) {
        Set<Ant> ants = world.getAnts();
        if (ants.isEmpty()) {
            return 0;
        }
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (Ant ant : ants) {
            int x = (int) ant.getX();
            int y = (int) ant.getY();
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        if (minX > maxX) {
            return 0;
        }
        return Math.max(maxX - minX + 1, maxY - minY + 1);
    }

    /**
     * Рендер состояния мира в PNG через World.paint (цвета приложения).
     */
    private static void saveFrame(World world, String path) throws Exception {
        BufferedImage image = new BufferedImage(Constants.WORLD_WIDTH, Constants.WORLD_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        world.paint(graphics);
        graphics.dispose();
        ImageIO.write(image, "PNG", new File(path));
    }
}
