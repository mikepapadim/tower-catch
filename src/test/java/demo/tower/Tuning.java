package demo.tower;

import java.util.Arrays;
import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/** Chooses the numbers of the pilot by hand: tries many sets, keeps the best, tries near them. The rival gets a fair chance. Seeds below 1,000,000. */
final class Tuning {

    static final boolean SHIP = Boolean.getBoolean("ship");

    public static void main(String[] args) {
        int rounds = args.length > 0 ? Integer.parseInt(args[0]) : 40;
        int sets = 96;
        int flights = 384;
        int best = 16;
        float[] middle = (SHIP ? Dive.NUMBERS : Pilot.NUMBERS).clone();
        var wide = new double[middle.length];
        Arrays.fill(wide, 0.25);
        var dice = new SplittableRandom(7);
        for (int round = 0; round < rounds; round++) {
            var tries = new float[sets][];
            for (int k = 0; k < sets; k++) {
                tries[k] = middle.clone();
                for (int j = 0; k > 0 && j < middle.length; j++) {
                    tries[k][j] *= (float) Math.exp(wide[j] * dice.nextGaussian());
                }
            }
            int first = 1000 * round;
            var score = new double[sets];
            IntStream.range(0, sets * flights).parallel().mapToObj(i -> {
                float[] tried = tries[i / flights];
                int f = i % flights;
                return new double[] {i / flights, points(tried, first + f, f % 2 == 0 ? Weather.Season.NORMAL : Weather.Season.HARD)};
            }).toList().forEach(r -> score[(int) r[0]] += r[1] / flights);
            var order = IntStream.range(0, sets).boxed().sorted(Comparator.comparingDouble(i -> -score[i])).toList();
            for (int j = 0; j < middle.length; j++) {
                double sum = 0;
                double square = 0;
                for (int b = 0; b < best; b++) {
                    double v = Math.log(tries[order.get(b)][j] / middle[j]);
                    sum += v / best;
                    square += v * v / best;
                }
                middle[j] *= (float) Math.exp(sum);
                wide[j] = Math.max(0.7 * Math.sqrt(Math.max(square - sum * sum, 0)) + 0.3 * wide[j], 0.01);
            }
            if (round % 5 == 4 || round == rounds - 1) {
                System.out.printf("round %d best %.3f middle before %.3f%n", round + 1, score[order.get(0)], score[0]);
            }
        }
        var text = new StringBuilder();
        for (float v : middle) {
            text.append(String.format("%.4gf, ", v));
        }
        System.out.println(text);
        for (var season : new Weather.Season[] {Weather.Season.NORMAL, Weather.Season.HARD}) {
            long caught = IntStream.range(0, 4096).parallel().filter(i -> fly(middle, 900_000 + i, season)[Flight.END] == Flight.CAUGHT).count();
            System.out.printf("%s caught %.1f%%%n", season, caught / 40.96);
        }
    }

    private static double points(float[] numbers, long seed, Weather.Season season) {
        var dice = new SplittableRandom(seed);
        var day = Weather.day(dice, season, SHIP);
        var s = fly(numbers, day, Weather.arrival(dice, SHIP));
        double off = s[Flight.END] == Flight.TOWER || s[Flight.END] == Flight.LOST ? 100 : Craft.off(s, day);
        return (s[Flight.END] == Flight.CAUGHT ? 1 + (SHIP ? 0.3 * s[Flight.FUEL] / Dive.FUEL : 0) : 0) + 0.5 / (1 + 0.3 * off);
    }

    static float[] fly(float[] numbers, long seed, Weather.Season season) {
        return fly(numbers, seed, season, SHIP);
    }

    static float[] fly(float[] numbers, long seed, Weather.Season season, boolean ship) {
        var dice = new SplittableRandom(seed);
        var day = Weather.day(dice, season, ship);
        return fly(numbers, day, Weather.arrival(dice, ship));
    }

    static float[] fly(float[] numbers, float[] day, float[] s) {
        var ask = new float[Flight.ASK];
        for (int i = 0; s[Flight.END] == 0; i++) {
            if (i % Flight.THINK == 0) {
                Craft.classic(s, day, numbers, ask);
            }
            Craft.step(s, day, ask);
            Craft.judge(s, day);
        }
        return s;
    }
}
