package demo.tower;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** 4,096 landings by the networks: on the GPU, and the same methods as plain Java on every core. The median of 15, after a warm-up of both. */
final class Speed {

    private static final int N = 4096;

    public static void main(String[] args) {
        for (boolean ship : new boolean[] {false, true}) {
            var brain = Brain.load(ship ? "/ship.bin" : "/booster.bin");
            var starts = new float[N][];
            var days = new float[N][];
            for (int i = 0; i < N; i++) {
                var dice = new SplittableRandom(900_000 + i);
                days[i] = Weather.day(dice, Weather.Season.NORMAL, ship);
                starts[i] = Weather.arrival(dice, ship);
            }
            var ends = new float[N][];
            double cpu = median(8, 15, () -> IntStream.range(0, N).parallel().forEach(i -> ends[i] = fly(brain, days[i].clone(), starts[i].clone())));
            try (var fleet = new Fleet(N, ship)) {
                fleet.shape.set(Fleet.BRAIN, 1);
                for (int i = 0; i < Brain.WEIGHTS; i++) {
                    fleet.brain.set(i, brain.get(i));
                }
                for (int i = 0; i < N; i++) {
                    fleet.put(i, starts[i], days[i]);
                }
                double gpu = median(8, 15, fleet::fly);
                int same = 0;
                double seconds = 0;
                for (int i = 0; i < N; i++) {
                    same += fleet.end(i)[Flight.END] == ends[i][Flight.END] ? 1 : 0;
                    seconds += ends[i][Flight.TIME];
                }
                System.out.printf("%s: GPU %.1f ms, %d threads of Java %.0f ms, %.0f times; %d of %d end the same; a flight takes %.0f s%n", ship ? "Ship" : "booster", gpu, Runtime.getRuntime().availableProcessors(), cpu, cpu / gpu,
                        same, N, seconds / N);
            }
        }
        System.exit(0);
    }

    private static final FloatArray ZEROS = new FloatArray(Brain.WEIGHTS);

    private static float[] fly(FloatArray brain, float[] day, float[] s) {
        var ask = new float[Flight.ASK];
        var in = new float[Brain.INPUTS];
        var one = new float[Brain.NEURONS];
        var two = new float[Brain.NEURONS];
        for (int i = 0; s[Flight.END] == 0; i++) {
            if (i % Flight.THINK == 0) {
                Craft.see(s, day, in);
                Brain.think(brain, ZEROS, Brain.NEURONS, 0, 0, in, one, two, ask);
            }
            Craft.step(s, day, ask);
            Craft.judge(s, day);
        }
        return s;
    }

    private static double median(int warm, int count, Runnable work) {
        double[] took = new double[count];
        for (int i = -warm; i < count; i++) {
            long start = System.nanoTime();
            work.run();
            if (i >= 0) {
                took[i] = (System.nanoTime() - start) / 1e6;
            }
        }
        Arrays.sort(took);
        return took[count / 2];
    }
}
