package demo.tower;

import java.util.SplittableRandom;

/** By hand: the same flights on the GPU and on the CPU. */
final class FleetTry {
    public static void main(String[] args) {
        int n = 4096;
        try (var fleet = new Fleet(n)) {
            for (var season : new Weather.Season[] {Weather.Season.NORMAL, Weather.Season.HARD}) {
                for (int i = 0; i < n; i++) {
                    var dice = new SplittableRandom(900_000 + i);
                    var day = Weather.day(dice, season);
                    fleet.put(i, Weather.arrival(dice), day);
                }
                for (int r = 0; r < 4; r++) {
                    long t = System.nanoTime();
                    fleet.fly();
                    System.out.printf("%.1f ms%n", (System.nanoTime() - t) / 1e6);
                }
                int caught = 0;
                int same = 0;
                double apart = 0;
                for (int i = 0; i < n; i++) {
                    var g = fleet.end(i);
                    caught += g[Flight.END] == Flight.CAUGHT ? 1 : 0;
                    if (i < 512) {
                        var c = Tuning.fly(Pilot.NUMBERS, 900_000 + i, season);
                        same += c[Flight.END] == g[Flight.END] ? 1 : 0;
                        apart = Math.max(apart, Math.hypot(c[0] - g[0], c[1] - g[1]));
                    }
                }
                System.out.printf("caught %.1f%%, same end as on the CPU %d of 512, at most %.3f m apart%n", caught / 40.96, same, apart);
            }
        }
    }
}
