package demo.tower;

import java.util.SplittableRandom;

/** Makes flights: a stage with its engines, where it comes in, and the weather of the day. */
final class Weather {

    /**
     * How hard the days are.
     *
     * @param wind near the ground, m/s, the usual size
     * @param jet at 11 km
     * @param gusts m/s
     * @param lost engines out of the 13, at most
     */
    record Season(float wind, float jet, float gusts, int lost) {

        /** What the pilot check calls normal wind. */
        static final Season NORMAL = new Season(5, 25, 1.5f, 0);
        /** Gusts and lost engines. */
        static final Season HARD = new Season(9, 40, 4, 3);
    }

    private static final double[] ANGLES = {0, 120, 240}; // the three in the middle, at 1 m; ten more at 2.7 m

    private Weather() {
    }

    static float[] day(SplittableRandom dice, Season season) {
        var day = new float[Flight.DAY];
        day[Flight.DRY] = Flight.DRY_MASS * (1 + 0.015f * (float) dice.nextGaussian());
        day[Flight.WIND_X] = season.wind * 0.7f * (float) dice.nextGaussian();
        day[Flight.WIND_Y] = season.wind * 0.7f * (float) dice.nextGaussian();
        day[Flight.JET_X] = season.jet * (0.6f + 0.5f * (float) dice.nextGaussian()); // it mostly blows to the east
        day[Flight.JET_Y] = season.jet * 0.5f * (float) dice.nextGaussian();
        day[Flight.GUSTS] = season.gusts * dice.nextFloat();
        for (int i = 0; i < 6; i++) {
            day[Flight.PHASE + i] = (float) (dice.nextDouble() * 2 * Math.PI);
        }
        day[Flight.PUSH_AT] = -1000;
        day[Flight.AIR] = 1 + 0.02f * (float) dice.nextGaussian();
        day[Flight.DRAG] = 1 + 0.06f * (float) dice.nextGaussian();
        day[Flight.POWER] = 1 + 0.01f * (float) dice.nextGaussian();
        var works = new boolean[13];
        java.util.Arrays.fill(works, true);
        int lost = season.lost == 0 ? 0 : dice.nextInt(season.lost + 1);
        for (int i = 0; i < lost; i++) {
            works[dice.nextInt(13)] = false;
        }
        engines(day, works);
        return day;
    }

    /** A day for the Ship: lighter, with three engines, of which at most one is lost. */
    static float[] day(SplittableRandom dice, Season season, boolean ship) {
        var day = day(dice, season);
        if (ship) {
            day[Flight.KIND] = 1;
            day[Flight.DRY] *= Dive.DRY_MASS / Flight.DRY_MASS;
            var works = new boolean[] {true, true, true};
            if (season.lost > 0 && dice.nextInt(3) == 0) {
                works[dice.nextInt(3)] = false;
            }
            shipEngines(day, works);
        }
        return day;
    }

    static void shipEngines(float[] day, boolean[] works) {
        var three = new boolean[13];
        System.arraycopy(works, 0, three, 0, 3);
        group(day, three, Flight.LIVE_13, 3);
        group(day, three, Flight.LIVE_5, 2);
        group(day, three, Flight.LIVE_3, 1);
    }

    /** Where the pilot of the Ship takes over: 7 km up, on its belly, its nose to the sea. */
    static float[] arrival(SplittableRandom dice, boolean ship) {
        if (!ship) {
            return arrival(dice);
        }
        var s = dive();
        s[Flight.X] += 200 * (float) dice.nextGaussian();
        s[Flight.Y] += 200 * (float) dice.nextGaussian();
        s[Flight.Z] += 80 * (float) dice.nextGaussian();
        s[Flight.VX] += 5 * (float) dice.nextGaussian();
        s[Flight.VY] += 5 * (float) dice.nextGaussian();
        s[Flight.VZ] += 4 * (float) dice.nextGaussian();
        s[Flight.WX] = 0.01f * (float) dice.nextGaussian();
        s[Flight.WY] = 0.01f * (float) dice.nextGaussian();
        s[Flight.FUEL] += 1000 * (float) dice.nextGaussian();
        return s;
    }

    private static final Ascent.Moment DIVE = Ascent.entry(Ascent.HOME, 0, Ascent.DIVE).getLast();

    /** The end of the way back from space without wind. */
    static float[] dive() {
        var s = new float[Flight.STATE];
        for (int k = 0; k < 3; k++) {
            s[Flight.X + k] = (float) DIVE.p()[k];
            s[Flight.VX + k] = (float) DIVE.v()[k];
        }
        s[Flight.QW] = 0.70710678f; // a quarter turn around y: the nose to the sea, the belly down
        s[Flight.QY] = 0.70710678f;
        s[Flight.FUEL] = Dive.FUEL;
        return s;
    }

    /** Which engines burn when 13, 5 or 3 are asked for. A lost one is replaced by one of the ring around it, as on Flight 16. */
    static void engines(float[] day, boolean[] works) {
        group(day, works, Flight.LIVE_13, 13);
        group(day, works, Flight.LIVE_5, 5);
        group(day, works, Flight.LIVE_3, 3);
    }

    private static final int[] ORDER = {0, 1, 2, 3, 8, 5, 10, 4, 9, 6, 11, 7, 12}; // those that lie opposite come one after the other

    /** Which of the 13 burn when so many are asked for. */
    static boolean[] burning(boolean[] works, int size) {
        var burn = new boolean[13];
        int count = 0;
        for (int i : ORDER) {
            if (works[i] && count < size) {
                burn[i] = true;
                count++;
            }
        }
        return burn;
    }

    private static void group(float[] day, boolean[] works, int at, int size) {
        boolean[] burn = burning(works, size);
        int count = 0;
        double x = 0;
        double y = 0;
        for (int i : ORDER) { // the order decides the last digit of the sum
            if (burn[i]) {
                double angle = Math.toRadians(i < 3 ? ANGLES[i] : 36 * (i - 3));
                double far = i < 3 ? 1 : 2.7;
                x += far * Math.cos(angle);
                y += far * Math.sin(angle);
                count++;
            }
        }
        day[at] = count;
        day[at + 1] = count == 0 ? 0 : (float) (x / count);
        day[at + 2] = count == 0 ? 0 : (float) (y / count);
    }

    /** The end of the way back without wind: 25 km up and 8 km out over the sea. */
    private static final Ascent.Moment BOOK = Ascent.fly(Ascent.BOOK, Ascent.HANDOVER).booster().getLast();

    /** Where the pilot takes over: near where the plan says, but not quite, and not quite as fast. */
    static float[] arrival(SplittableRandom dice) {
        var s = start(BOOK);
        s[Flight.X] += 250 * (float) dice.nextGaussian();
        s[Flight.Y] += 250 * (float) dice.nextGaussian();
        s[Flight.VX] += 6 * (float) dice.nextGaussian();
        s[Flight.VY] += 6 * (float) dice.nextGaussian();
        s[Flight.VZ] += 12 * (float) dice.nextGaussian();
        s[Flight.WX] = 0.01f * (float) dice.nextGaussian();
        s[Flight.WY] = 0.01f * (float) dice.nextGaussian();
        s[Flight.FUEL] += 3000 * (float) dice.nextGaussian();
        return s;
    }

    /** The state of the pilot's flight from a moment of the way back. */
    static float[] start(Ascent.Moment m) {
        var s = new float[Flight.STATE];
        for (int k = 0; k < 3; k++) {
            s[Flight.X + k] = (float) m.p()[k];
            s[Flight.VX + k] = (float) m.v()[k];
        }
        double[] n = m.nose(); // the shortest turn from upright to there
        double w = Math.sqrt((1 + n[2]) / 2);
        s[Flight.QW] = (float) w;
        s[Flight.QX] = (float) (-n[1] / (2 * w));
        s[Flight.QY] = (float) (n[0] / (2 * w));
        s[Flight.FUEL] = (float) m.fuel();
        return s;
    }
}
