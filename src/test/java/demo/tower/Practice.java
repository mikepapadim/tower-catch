package demo.tower;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.nn.optim.Adam;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** Second lesson: get better by trying. Pairs of brains that differ in opposite ways fly the same day, and every pair votes for the better one. */
final class Practice {

    static final FloatArray ZEROS = new FloatArray(Brain.WEIGHTS);
    static {
        ZEROS.init(0);
    }
    private static final boolean RANKS = Boolean.getBoolean("ranks"); // else what the flights are worth counts itself
    private static final int NOISE = 1 << 22;
    private static final int PAIRS = 8192;

    /** What a flight is worth. */
    static float points(float end, float off) {
        float far = end == Flight.TOWER || end == Flight.LOST ? 100 : Math.min(off, 100);
        return (end == Flight.CAUGHT ? 1 : 0) + 0.5f / (1 + 0.3f * far);
    }

    public static void main(String[] args) throws Exception {
        Path in = Path.of(args[0]);
        Path out = Path.of(args[1]);
        int seconds = Integer.parseInt(args[2]);
        float spread = Float.parseFloat(args[3]);
        float rate = Float.parseFloat(args[4]);
        var dice = new SplittableRandom(Long.getLong("seed", 11));
        var noise = new FloatArray(NOISE + Brain.WEIGHTS);
        IntStream.range(0, 256).parallel().forEach(p -> {
            var own = new SplittableRandom(77 + p);
            for (int i = p; i < NOISE + Brain.WEIGHTS; i += 256) {
                noise.set(i, (float) own.nextGaussian());
            }
        });
        float[] start = load(in);
        var learned = Tensor.parameter(Tensor.of(start, Brain.WEIGHTS));
        var adam = new Adam(List.of(learned), rate);
        try (var fleet = new Fleet(2 * PAIRS, noise); var test = new Fleet(8192)) {
            fleet.shape.set(Fleet.BRAIN, 1);
            test.shape.set(Fleet.BRAIN, 1);
            put(fleet.brain, start);
            put(test.brain, start);
            double best = score(test, "at the start");
            long begin = System.nanoTime();
            long seed = 10_000_000L * Long.getLong("seed", 11);
            var points = new float[2 * PAIRS];
            for (int generation = 1; System.nanoTime() - begin < seconds * 1e9; generation++) {
                long first = seed;
                IntStream.range(0, PAIRS).parallel().forEach(p -> {
                    var own = new SplittableRandom(first + p);
                    var day = Weather.day(own, p % 5 == 0 ? Weather.Season.NORMAL : Weather.Season.HARD, Tuning.SHIP);
                    var s = Weather.arrival(own, Tuning.SHIP);
                    if (p % 5 == 1) { // a hand pushes it, somewhere on the way
                        day[Flight.PUSH_X] = 15 * (float) own.nextGaussian();
                        day[Flight.PUSH_Y] = 15 * (float) own.nextGaussian();
                        day[Flight.PUSH_AT] = (Tuning.SHIP ? 60 : 25) + (Tuning.SHIP ? 55 : 25) * own.nextFloat();
                    }
                    fleet.put(p, s, day);
                    fleet.put(p + PAIRS, s, day);
                    int from = own.nextInt(NOISE);
                    fleet.from.set(p, from);
                    fleet.from.set(p + PAIRS, from);
                    fleet.spread.set(p, spread);
                    fleet.spread.set(p + PAIRS, -spread);
                });
                seed += PAIRS;
                fleet.fly();
                for (int i = 0; i < points.length; i++) {
                    points[i] = points(fleet.end.get(Flight.END * 2 * PAIRS + i), fleet.off.get(i));
                    if (Tuning.SHIP && fleet.end.get(Flight.END * 2 * PAIRS + i) == Flight.CAUGHT) { // and do not waste fuel
                        points[i] += 0.3f * fleet.end.get(Flight.FUEL * 2 * PAIRS + i) / Dive.FUEL;
                    }
                }
                float[] rank = RANKS ? ranks(points) : points;
                var votes = new float[PAIRS];
                var gradient = new float[Brain.WEIGHTS];
                for (int p = 0; p < PAIRS; p++) {
                    votes[p] = (rank[p] - rank[p + PAIRS]) / (PAIRS * spread);
                }
                IntStream.range(0, 32).parallel().mapToObj(part -> {
                    var sum = new float[Brain.WEIGHTS];
                    for (int p = part; p < PAIRS; p += 32) {
                        int from = fleet.from.get(p);
                        for (int w = 0; w < sum.length; w++) {
                            sum[w] += votes[p] * noise.get(from + w);
                        }
                    }
                    return sum;
                }).toList().forEach(sum -> {
                    for (int w = 0; w < sum.length; w++) {
                        gradient[w] += sum[w];
                    }
                });
                learned.mul(Tensor.of(gradient, Brain.WEIGHTS)).sum().neg().backward();
                adam.step();
                float[] now = learned.toFloatArray();
                adam.zeroGrad();
                put(fleet.brain, now);
                if (generation % 100 == 0) {
                    put(test.brain, now);
                    double score = score(test, String.format("generation %d, %.0f s", generation, (System.nanoTime() - begin) / 1e9));
                    if (score > best) {
                        best = score;
                        save(fleet.brain, out);
                    }
                }
            }
        }
        System.exit(0);
    }

    /** On days for choosing, seeds from 5,000,000; the last test uses others. */
    private static double score(Fleet test, String when) {
        double[] caught = {rate(test, Weather.Season.NORMAL, 5_000_000), rate(test, Weather.Season.HARD, 5_100_000)};
        System.out.printf("%s: normal %.2f%%, hard %.2f%%%n", when, 100 * caught[0], 100 * caught[1]);
        return caught[0] + 2 * caught[1];
    }

    static double rate(Fleet fleet, Weather.Season season, long first) {
        IntStream.range(0, fleet.flights).parallel().forEach(i -> {
            var dice = new SplittableRandom(first + i);
            var day = Weather.day(dice, season, Tuning.SHIP);
            fleet.put(i, Weather.arrival(dice, Tuning.SHIP), day);
        });
        fleet.fly();
        int caught = 0;
        for (int i = 0; i < fleet.flights; i++) {
            caught += fleet.end.get(Flight.END * fleet.flights + i) == Flight.CAUGHT ? 1 : 0;
        }
        return caught / (double) fleet.flights;
    }

    private static float[] ranks(float[] points) {
        var order = IntStream.range(0, points.length).boxed().sorted(Comparator.comparingDouble(i -> points[i])).toList();
        var rank = new float[points.length];
        for (int i = 0; i < points.length; i++) {
            rank[order.get(i)] = i / (points.length - 1f) - 0.5f;
        }
        return rank;
    }

    private static void put(FloatArray to, float[] from) {
        for (int i = 0; i < from.length; i++) {
            to.set(i, from[i]);
        }
    }

    static void save(FloatArray brain, Path file) throws IOException {
        var bytes = ByteBuffer.allocate(4 * Brain.WEIGHTS).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < Brain.WEIGHTS; i++) {
            bytes.putFloat(brain.get(i));
        }
        Files.write(file, bytes.array());
    }

    static float[] load(Path file) throws IOException {
        var numbers = new float[Brain.WEIGHTS];
        ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(numbers);
        return numbers;
    }
}
