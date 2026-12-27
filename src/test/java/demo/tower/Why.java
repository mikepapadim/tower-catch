package demo.tower;

import java.util.SplittableRandom;
import java.util.TreeMap;

/** By hand: how the flights of the Ship's pilot by hand end that end badly. */
final class Why {
    public static void main(String[] args) {
        for (var season : new Weather.Season[] {Weather.Season.NORMAL, Weather.Season.HARD}) {
            var ends = new TreeMap<String, Integer>();
            for (int i = 0; i < 1500; i++) {
                var dice = new SplittableRandom(i);
                var day = Weather.day(dice, season, true);
                var s = Tuning.fly(Dive.NUMBERS, day, Weather.arrival(dice, true));
                double[] a = Scene.axes(s[Flight.QW], s[Flight.QX], s[Flight.QY], s[Flight.QZ]);
                float up = Dive.PINS - Dive.middle(day[0], s[Flight.FUEL]);
                String why = switch ((int) s[Flight.END]) {
                    case 1 -> "caught";
                    case 3 -> "tower";
                    case 5 -> s[Flight.TIME] > 149 ? "too late, fuel " + (s[Flight.FUEL] > 0) : "lost";
                    default -> Math.abs(s[0] + up * a[6]) > 3 ? s[0] > 0 ? "x+" : "x-" : Math.abs(s[1] + up * a[7]) > 2 ? "y" : -s[5] > 3 ? s[Flight.FUEL] > 0 ? "fast" : "no fuel" : Math.hypot(a[6], a[7]) > .07 ? "tilt" : Math.hypot(s[3], s[4]) > 1.5 ? "side" : "roll";
                };
                ends.merge(why, 1, Integer::sum);
            }
            System.out.println(season + " " + ends);
        }
        System.exit(0);
    }
}
