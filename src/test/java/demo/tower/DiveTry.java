package demo.tower;

import java.util.SplittableRandom;

/** By hand: one flight of the Ship, in numbers. */
final class DiveTry {
    public static void main(String[] args) {
        var dice = new SplittableRandom(Long.parseLong(args[0]));
        var day = Weather.day(dice, args.length > 1 ? Weather.Season.HARD : Weather.Season.NORMAL, true);
        var s = Weather.arrival(dice, true);
        var ask = new float[Flight.ASK];
        for (int i = 0; s[Flight.END] == 0; i++) {
            if (i % Flight.THINK == 0) {
                Dive.classic(s, day, Dive.NUMBERS, ask);
            }
            if (s[Flight.RING] == 0 ? i % 500 == 0 : i % 25 == 0) {
                print(s);
            }
            Dive.step(s, day, ask);
            Dive.judge(s, day);
        }
        print(s);
        System.out.println("end " + s[Flight.END] + " off " + Dive.off(s, day));
    }

    private static void print(float[] s) {
        double[] a = Scene.axes(s[Flight.QW], s[Flight.QX], s[Flight.QY], s[Flight.QZ]);
        System.out.printf("%6.2f s  %7.1f %7.1f %7.1f m  %6.1f %6.1f %6.1f m/s  nose %5.2f %5.2f %5.2f belly %5.2f %5.2f %5.2f  thrust %.2f of %.0f flaps %.2f %.2f %.2f fuel %.1f%n", s[Flight.TIME], s[0], s[1], s[2], s[3],
                s[4], s[5], a[6], a[7], a[8], a[0], a[1], a[2], s[Flight.THRUST], s[Flight.RING], s[Flight.FIN_X], s[Flight.FIN_Y], s[Flight.ROLL], s[Flight.FUEL] / 1000);
    }
}
