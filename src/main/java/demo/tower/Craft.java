package demo.tower;

/** Which of the two stages it is decides which class knows what to do. */
final class Craft {

    private Craft() {
    }

    static boolean ship(float[] day) {
        return day[Flight.KIND] == 1;
    }

    static void step(float[] s, float[] day, float[] ask) {
        if (day[Flight.KIND] == 1) {
            Dive.step(s, day, ask);
        } else {
            Flight.step(s, day, ask);
        }
    }

    static void judge(float[] s, float[] day) {
        if (day[Flight.KIND] == 1) {
            Dive.judge(s, day);
        } else {
            Flight.judge(s, day);
        }
    }

    static float off(float[] s, float[] day) {
        return day[Flight.KIND] == 1 ? Dive.off(s, day) : Flight.off(s, day);
    }

    static void see(float[] s, float[] day, float[] in) {
        if (day[Flight.KIND] == 1) {
            Dive.see(s, day, in);
        } else {
            Brain.see(s, day, in);
        }
    }

    static void classic(float[] s, float[] day, float[] n, float[] ask) {
        if (day[Flight.KIND] == 1) {
            Dive.classic(s, day, n, ask);
        } else {
            Pilot.classic(s, day, n, ask);
        }
    }

    static float middle(float[] s, float[] day) {
        return day[Flight.KIND] == 1 ? Dive.middle(day[Flight.DRY], s[Flight.FUEL]) : Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
    }
}
