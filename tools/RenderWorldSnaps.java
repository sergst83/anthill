import ru.sergst.anthill.entities.World;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;

/**
 * Headless-рендер снимков мира в PNG: картинка мира каждые frameEvery тиков
 * (муравьи чёрные/зелёные, дом красный, еда маджента, феромон — градации жёлтого).
 * Запуск: java -cp /tmp/tools_classes:build/classes/java/main RenderWorldSnaps <ticks> <frameEvery> <outDir>
 * Картинки смотреть read_file (они PNG).
 */
public class RenderWorldSnaps {
    public static void main(String[] args) throws Exception {
        int ticks = args.length > 0 ? Integer.parseInt(args[0]) : 30000;
        int frameEvery = args.length > 1 ? Integer.parseInt(args[1]) : 1500;
        String outDir = args.length > 2 ? args[2] : "/tmp/anthill_frames";
        new File(outDir).mkdirs();

        World world = new World();
        world.getTimer().stop();

        Method computeWorldTick = World.class.getDeclaredMethod("computeWorldTick");
        computeWorldTick.setAccessible(true);

        paintFrame(world, outDir + "/frame_000000.png");

        for (int i = 0; i < ticks; i++) {
            computeWorldTick.invoke(world);
            if ((i + 1) % frameEvery == 0) {
                paintFrame(world, String.format(outDir + "/frame_%06d.png", i + 1));
            }
        }
        paintFrame(world, outDir + "/frame_final.png");
        System.out.println("Rendered frames to " + outDir + " (" + ticks + " ticks, every " + frameEvery + ")");
    }

    private static void paintFrame(World world, String path) throws Exception {
        BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        world.paint(graphics);
        graphics.dispose();
        ImageIO.write(image, "png", new File(path));
    }
}