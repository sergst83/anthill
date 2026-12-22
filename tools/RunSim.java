import ru.sergst.anthill.entities.Ant;
import ru.sergst.anthill.entities.World;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;

public class RunSim {
    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: java RunSim <number_of_ticks>");
            System.exit(1);
        }

        int ticks;
        try {
            ticks = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            System.err.println("Invalid tick count: " + args[0]);
            System.exit(1);
            return;
        }

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        String logFileName = "/tmp/anthill_telemetry_" + timestamp + ".log";
        try {
            PrintStream log = new PrintStream(new File(logFileName));
            System.setOut(log);
            System.setErr(log);
            System.out.println("Simulation started at " + new Date());
            System.out.println("Target ticks: " + ticks);
            System.out.println("Log file: " + logFileName);
        } catch (FileNotFoundException e) {
            e.printStackTrace();
            System.exit(1);
        }

        World world = new World();
        world.getTimer().stop();

        try {
            Method computeWorldTick = World.class.getDeclaredMethod("computeWorldTick");
            computeWorldTick.setAccessible(true);
            for (int i = 0; i < ticks; i++) {
                computeWorldTick.invoke(world);
                if (i % 1000 == 0) {
                    long withFood = world.getAnts().stream().filter(Ant::isWithFood).count();
                    double minDist = world.getAnts().stream().filter(Ant::isWithFood)
                            .mapToDouble(ant -> ant.getLocation().distance(world.getAntHomes().get(0).getLocation()))
                            .min().orElse(-1);
                    System.out.printf("STAT tick=%d ants=%d withFood=%d foods=%d marked=%d collected=%d atHome=%d minDist=%.1f blocked=%d escaped=%d moved=%d wfMoved=%d nearHome=%d %s%n",
                            i, world.getAnts().size(), withFood,
                            world.getFoods().size(), world.markCount(), world.getCollectedFoods(),
                            world.getAnts().stream().filter(ant -> ant.intersects(world.getAntHomes().get(0))).count(), minDist,
                            world.debugBlockedLastTick, world.debugEscapedLastTick, world.debugMovedLastTick, world.debugWithFoodMovedLastTick, world.debugWithFoodNearHomeLastTick, world.debugSnapshot());
                }
            }
        } catch (ReflectiveOperationException e) {
            e.printStackTrace();
            System.exit(1);
        }

        System.out.println("Simulation finished at " + new Date());
        System.out.println("Final COLLECTED: " + world.getCollectedFoods());
    }
}
