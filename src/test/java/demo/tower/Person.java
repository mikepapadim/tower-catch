package demo.tower;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.TreeMap;

/** By hand: a stand-in for a person at the keyboard. It sees the flight late, misjudges where it is, and can only hold keys or let go. How often does it catch the booster? */
final class Person {

    private static final double STEP = 0.05;

    public static void main(String[] args) {
        for (float from : new float[] {90, 180, 270, 0}) {
            for (float wind : new float[] {0, 3, 5, 8, 11, 14}) {
                int caught = 0;
                int idle = 0;
                for (int i = 0; i < 50; i++) {
                    double late = new double[] {0.2, 0.4, 0.7}[i % 3];
                    caught += fly(100 + i, late, 1.5f, wind, from, true).startsWith("Caught") ? 1 : 0;
                    idle += fly(100 + i, late, 1.5f, wind, from, false).startsWith("Caught") ? 1 : 0;
                }
                System.out.printf("wind %2.0f m/s from %3.0f degrees: caught %2d of 50, with W and S alone %d%n", wind, from, caught, idle);
            }
        }
    }

    /** @param wrong how far off its idea of the middle of the arms is, in m, high up; less further down */
    static String fly(long seed, double late, float wrong, float wind, float from, boolean side) {
        var works = Wish.works(0, false);
        var mission = new Mission(Brain.load("/booster.bin"), new Mission.Settings(wind, from, 0.3f * wind, works, Mission.Pilots.NETWORK), seed, false);
        mission.toThree();
        mission.change(new Mission.Settings(wind, from, 0.3f * wind, works, Mission.Pilots.YOU));
        var seen = new ArrayDeque<float[]>();
        while (mission.end() == 0) {
            seen.add(mission.state.clone());
            float[] s = seen.size() > late / STEP ? seen.poll() : seen.peek();
            float height = s[Flight.Z] + 34 - Flight.ARMS; // of the pins over the arms, about
            float down = -s[Flight.VZ];
            float off = wrong * Math.min(1, height / 150);
            float want = Math.max(2.4f, 0.2f * height);
            mission.stickX = hold(mission.stickX, side ? key((height > 90 ? 8 : 0) + off - mission.toX) : 0);
            mission.stickY = hold(mission.stickY, side ? key(off - mission.toY) : 0);
            mission.thrust = hold(mission.thrust, down > want ? 1 : down < want * 0.6f ? -1 : 0);
            mission.go(STEP);
        }
        return mission.result();
    }

    private static int key(float way) {
        return way > 0.8f ? 1 : way < -0.8f ? -1 : 0;
    }

    /** What the page makes of a key. */
    private static float hold(float is, float want) {
        return is + Math.clamp(want - is, (float) -STEP * 4, (float) STEP * 4);
    }
}
