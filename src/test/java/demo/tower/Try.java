package demo.tower;

import java.util.SplittableRandom;
import java.util.stream.IntStream;

/** By hand, on the CPU: flies the classic pilot and says how it ends. */
final class Try {

    public static void main(String[] args) {
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 500;
        for (var season : new Weather.Season[] {new Weather.Season(0, 0, 0, 0), Weather.Season.NORMAL, Weather.Season.HARD}) {
            var ends = new int[6];
            var offs = new float[n];
            float[][] all = IntStream.range(0, n).parallel().mapToObj(i -> fly(new SplittableRandom(1000 + i), season, i < 0)).toArray(float[][]::new);
            double fuel = 0;
            double time = 0;
            for (float[] s : all) {
                ends[(int) s[Flight.END]]++;
                fuel += s[Flight.FUEL] / n;
                time += s[Flight.TIME] / n;
            }
            System.out.printf("%s caught %.1f%% missed %d tower %d ground %d lost %d; fuel left %.0f, time %.1f%n", season, 100.0 * ends[1] / n, ends[2], ends[3], ends[4], ends[5], fuel, time);
        }
        fly(new SplittableRandom(1000), Weather.Season.NORMAL, true);
    }

    static float[] fly(SplittableRandom dice, Weather.Season season, boolean tell) {
        var day = Weather.day(dice, season);
        var s = Weather.arrival(dice);
        var ask = new float[Flight.ASK];
        for (int i = 0; s[Flight.END] == 0; i++) {
            if (i % Flight.THINK == 0) {
                Pilot.classic(s, day, Pilot.NUMBERS, ask);
            }
            if (tell && i % 100 == 0) {
                say(s, ask);
            }
            Flight.step(s, day, ask);
            Flight.judge(s, day);
        }
        if (tell) {
            say(s, ask);
            System.out.println("off " + Flight.off(s, day));
        }
        return s;
    }

    static void say(float[] s, float[] ask) {
        System.out.printf("t %5.1f  p %7.1f %7.1f %7.0f  v %6.1f %6.1f %7.1f  nose %6.3f %6.3f  ring %2.0f thrust %4.1f  fin %5.2f %5.2f gim %5.2f %5.2f fuel %5.1f end %.0f%n", s[Flight.TIME], s[0], s[1], s[2], s[3], s[4], s[5],
                2 * (s[7] * s[9] + s[6] * s[8]), 2 * (s[8] * s[9] - s[6] * s[7]), s[Flight.RING], s[Flight.THRUST], ask[3], ask[4], ask[1], ask[2], s[Flight.FUEL] / 1000, s[Flight.END]);
    }
}
