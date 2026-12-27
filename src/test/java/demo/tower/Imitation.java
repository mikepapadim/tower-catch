package demo.tower;

import java.nio.file.Path;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.JitnnRuntime;
import ai.beestream.jitnn.nn.Linear;
import ai.beestream.jitnn.nn.Sequential;
import ai.beestream.jitnn.nn.Tanh;
import ai.beestream.jitnn.nn.optim.Adam;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** First lesson: do what the pilot by hand does. The network flies more and more of it by itself, and is told what the other would have done. */
final class Imitation {

    private static final int BATCH = 4096;

    public static void main(String[] args) throws Exception {
        int rounds = Integer.parseInt(args[0]);
        int steps = Integer.parseInt(args[1]);
        int flights = 3000;
        var one = new Linear(Brain.INPUTS, Brain.NEURONS, 1);
        var two = new Linear(Brain.NEURONS, Brain.NEURONS, 2);
        var three = new Linear(Brain.NEURONS, Flight.ASK, 3);
        var net = new Sequential(one, new Tanh(), two, new Tanh(), three, new Tanh());
        var adam = new Adam(net.parameters(), 2e-3f);
        var dice = new SplittableRandom(3);
        var xs = new java.util.ArrayList<float[]>();
        var ys = new java.util.ArrayList<float[]>();
        long begin = System.nanoTime();
        for (int round = 0; round < rounds; round++) {
            var brain = flat(one, two, three);
            int first = 2_000_000 + round * flights;
            double own = round == 0 ? 0 : Math.min(1, 0.3 + 0.1 * round); // the part of the flights that the network flies
            var seen = IntStream.range(0, flights).parallel().mapToObj(i -> lesson(brain, first + i, i < own * flights)).toList();
            int caught = 0;
            for (var lesson : seen) {
                xs.addAll(lesson.in);
                ys.addAll(lesson.ask);
                caught += lesson.net && lesson.caught ? 1 : 0;
            }
            double loss = 0;
            for (int step = 0; step < steps; step++) {
                var x = new float[BATCH * Brain.INPUTS];
                var y = new float[BATCH * Flight.ASK];
                for (int b = 0; b < BATCH; b++) {
                    int at = dice.nextInt(xs.size());
                    System.arraycopy(xs.get(at), 0, x, b * Brain.INPUTS, Brain.INPUTS);
                    System.arraycopy(ys.get(at), 0, y, b * Flight.ASK, Flight.ASK);
                }
                Tensor off = net.forward(Tensor.of(x, BATCH, Brain.INPUTS)).sub(Tensor.of(y, BATCH, Flight.ASK));
                Tensor sum = off.square().mean();
                sum.backward();
                adam.step();
                JitnnRuntime.sync(sum);
                loss += sum.item() / steps;
                adam.zeroGrad();
            }
            System.out.printf("round %d: %d moments, the network caught %d of %d, loss %.5f, %.0f s%n", round, xs.size(), caught, (int) (own * flights), loss, (System.nanoTime() - begin) / 1e9);
        }
        Practice.save(flat(one, two, three), Path.of(args[2]));
        System.exit(0);
    }

    record Lesson(java.util.List<float[]> in, java.util.List<float[]> ask, boolean net, boolean caught) {
    }

    private static Lesson lesson(FloatArray brain, long seed, boolean net) {
        var dice = new SplittableRandom(seed);
        var day = Weather.day(dice, seed % 3 == 0 ? Weather.Season.NORMAL : Weather.Season.HARD, Tuning.SHIP);
        var s = Weather.arrival(dice, Tuning.SHIP);
        var ask = new float[Flight.ASK];
        var told = new float[Flight.ASK];
        var one = new float[Brain.NEURONS];
        var two = new float[Brain.NEURONS];
        var ins = new java.util.ArrayList<float[]>();
        var asks = new java.util.ArrayList<float[]>();
        var zeros = Practice.ZEROS;
        for (int i = 0; s[Flight.END] == 0; i++) {
            if (i % Flight.THINK == 0) {
                var in = new float[Brain.INPUTS];
                float mx = s[Flight.MEMORY_X];
                float my = s[Flight.MEMORY_Y];
                Craft.classic(s, day, Tuning.SHIP ? Dive.NUMBERS : Pilot.NUMBERS, told);
                s[Flight.MEMORY_X] = mx; // both remember in the same way
                s[Flight.MEMORY_Y] = my;
                Craft.see(s, day, in);
                if (net) {
                    Brain.think(brain, zeros, Brain.NEURONS, 0, 0, in, one, two, ask);
                } else {
                    System.arraycopy(told, 0, ask, 0, ask.length);
                }
                if (i % (3 * Flight.THINK) == 0 || s[Flight.RING] != 0 && i % Flight.THINK == 0 && dice.nextInt(3) > 0) {
                    ins.add(in);
                    var y = told.clone();
                    y[0] = (float) Math.sqrt(Math.min(told[0], 13) / 3.25) - 1;
                    asks.add(y);
                }
            }
            Craft.step(s, day, ask);
            Craft.judge(s, day);
        }
        return new Lesson(ins, asks, net, s[Flight.END] == Flight.CAUGHT);
    }

    /** One row of weights for each neuron, its bias at the end. */
    private static FloatArray flat(Linear... layers) {
        var all = new FloatArray(Brain.WEIGHTS);
        int at = 0;
        for (var layer : layers) {
            float[] w = layer.weight().toFloatArray();
            float[] b = layer.bias().toFloatArray();
            int out = b.length;
            int in = w.length / out;
            boolean rows = layer.weight().dim(0) == out && (in != out || ROWS);
            for (int n = 0; n < out; n++) {
                for (int k = 0; k < in; k++) {
                    all.set(at++, rows ? w[n * in + k] : w[k * out + n]);
                }
                all.set(at++, b[n]);
            }
        }
        return all;
    }

    private static final boolean ROWS = new Linear(2, 3, 1).weight().dim(0) == 3;
}
