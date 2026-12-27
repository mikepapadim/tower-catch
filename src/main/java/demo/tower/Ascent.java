package demo.tower;

import java.util.ArrayList;
import java.util.List;

/**
 * The way up, the separation, the booster's way back to where the pilot takes over, and the Ship's way to space. In double precision, around a round
 * Earth that turns. The axes are those of {@link Flight}; the middle of the Earth is far below. Here the stages point where the plan says, as fast as
 * they can turn; only close to the tower do fins and engines have to turn them.
 */
final class Ascent {

    static final double EARTH = 6_374_000;
    private static final double PULL = 3.986004e14;
    private static final double SPIN = 7.292115e-5;
    static final double[] AXIS = {0, SPIN * Math.cos(Math.toRadians(25.996)), SPIN * Math.sin(Math.toRadians(25.996))};
    private static final double STEP = 0.05;

    static final double BOOSTER_FUEL = 3_650_000;
    static final double SHIP_DRY = 165_000; // guess, with its load
    static final double SHIP_FUEL = 1_600_000;
    static final double MECO = 138; // s, as on Flight 16
    static final double APART = 140;
    static final double BACK = 145; // the booster's engines burn again
    static final double BACK_POWER = 0.79; // so that it takes as long as on Flight 16
    static final double HANDOVER = 25_000; // m, here the pilot takes over
    static final double SHIP_FLOW = 3 * 757.7 + 3 * 733.4; // kg/s
    static final double SHIP_PUSH = 3 * 2_601_000.0 + 3 * 2_697_000.0; // N in vacuum

    /** One moment. @param p metres, @param v m/s over the ground, @param nose where it points, @param engines how many burn, at which part of their power */
    record Moment(double time, double[] p, double[] v, double[] nose, double fuel, int engines, double throttle) {

        double height() {
            return Ascent.height(p);
        }

        double speed() {
            return length(v);
        }
    }

    /**
     * What there is to choose.
     *
     * @param lean degrees from upright when the engines go out
     * @param north degrees that it flies north of east
     * @param up degrees above the horizon that the booster points while it brakes
     * @param burn seconds that it does, with 33 engines first and then 13
     * @param aside degrees that it points to the side
     */
    record Plan(double lean, double north, double up, double burn, double aside) {
    }

    /** The plan of a day without wind: 1,500 m above the pad at 6:04, when the landing burn of Flight 16 began. AscentSolve finds it. */
    static final Plan BOOK = new Plan(62, -8, -14.7802, 36.6399, -0.1936);

    record Way(List<Moment> together, List<Moment> booster, Moment apart) {
    }

    private Ascent() {
    }

    static double height(double[] p) {
        return Math.sqrt(p[0] * p[0] + p[1] * p[1] + (p[2] + EARTH) * (p[2] + EARTH)) - EARTH;
    }

    static double length(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    static double[] unit(double... a) {
        double size = Math.max(length(a), 1e-12);
        return new double[] {a[0] / size, a[1] / size, a[2] / size};
    }

    /** Gravity, and what the turning of the Earth adds. */
    static double[] fall(double[] p, double[] v) {
        double z = p[2] + EARTH;
        double r = Math.sqrt(p[0] * p[0] + p[1] * p[1] + z * z);
        double g = -PULL / (r * r * r);
        double[] a = {g * p[0], g * p[1], g * z};
        double[] c = cross(AXIS, v);
        double[] f = cross(AXIS, cross(AXIS, new double[] {p[0], p[1], z}));
        for (int k = 0; k < 3; k++) {
            a[k] -= 2 * c[k] + f[k];
        }
        return a;
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** Runge and Kutta's fourth order. @param push N along the nose, @param face m2 times the drag coefficient; 0 takes it from the speed */
    static void move(double[] p, double[] v, double[] nose, double push, double lost, double mass, double face, double h) {
        double[][] kp = new double[4][];
        double[][] kv = new double[4][];
        double[] at = p.clone();
        double[] go = v.clone();
        for (int i = 0; i < 4; i++) {
            double up = Math.max(height(at), 0);
            double[] a = fall(at, go);
            double speed = length(go);
            double pressure = up > 120_000 ? 0 : Flight.pressure((float) up);
            double density = up > 120_000 ? 0 : Flight.density((float) up);
            double mach = speed / (20.0468 * Math.sqrt(Flight.temperature((float) up)));
            double area = face > 0 ? face : Flight.FACE * Flight.drag((float) mach);
            double thrust = Math.max(push - lost * pressure, 0);
            for (int k = 0; k < 3; k++) {
                a[k] += (thrust * nose[k] - 0.5 * density * speed * area * go[k]) / mass;
            }
            kp[i] = go.clone();
            kv[i] = a;
            if (i < 3) {
                double part = i < 2 ? 0.5 * h : h;
                for (int k = 0; k < 3; k++) {
                    at[k] = p[k] + part * kp[i][k];
                    go[k] = v[k] + part * kv[i][k];
                }
            }
        }
        for (int k = 0; k < 3; k++) {
            p[k] += h / 6 * (kp[0][k] + 2 * kp[1][k] + 2 * kp[2][k] + kp[3][k]);
            v[k] += h / 6 * (kv[0][k] + 2 * kv[1][k] + 2 * kv[2][k] + kv[3][k]);
        }
    }

    /** Turns the nose towards a direction, at most so many degrees a second. */
    static double[] turn(double[] nose, double[] to, double most) {
        double cos = Math.clamp(nose[0] * to[0] + nose[1] * to[1] + nose[2] * to[2], -1, 1);
        double angle = Math.acos(cos);
        double step = Math.toRadians(most) * STEP;
        if (angle <= step) {
            return to;
        }
        double part = step / angle;
        double a = Math.sin((1 - part) * angle) / Math.sin(angle);
        double b = Math.sin(part * angle) / Math.sin(angle);
        return unit(a * nose[0] + b * to[0], a * nose[1] + b * to[1], a * nose[2] + b * to[2]);
    }

    static double smooth(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static Way fly(Plan plan, double low) {
        double[] p = {0, 0, 60}; // the middle of the whole rocket
        double[] v = {0, 0, 0};
        double[] nose = {0, 0, 1};
        double[] way = {Math.cos(Math.toRadians(plan.north)), Math.sin(Math.toRadians(plan.north)), 0};
        double fuel = BOOSTER_FUEL;
        var together = new ArrayList<Moment>();
        double t = 0;
        int i = 0;
        for (; t < APART - 1e-9; i++, t = i * STEP) {
            double lean = Math.toRadians(plan.lean) * ease((t - 12) / (MECO - 12));
            nose = turn(nose, unit(Math.sin(lean) * way[0], Math.sin(lean) * way[1], Math.cos(lean)), 3);
            int engines = t < MECO ? 33 : 5;
            double throttle = t < MECO ? 0.99 - 0.2 * smooth((t - 40) / 8) * smooth((78 - t) / 8) : 0.5; // gently where the air pushes most
            if (i % 5 == 0) {
                together.add(new Moment(t, p.clone(), v.clone(), nose, fuel, engines, throttle));
            }
            double mass = Flight.DRY_MASS + fuel + SHIP_DRY + SHIP_FUEL;
            double mach = length(v) / 320;
            move(p, v, nose, engines * throttle * Flight.ENGINE_VACUUM, engines * throttle * Flight.ENGINE_AIR, mass, Flight.FACE * (0.3 + 0.35 * Math.exp(-(mach - 1.2) * (mach - 1.2) * 2)), STEP);
            fuel -= engines * throttle * Flight.ENGINE_FLOW * STEP;
        }
        var apart = new Moment(t, p.clone(), v.clone(), nose, fuel, 0, 0);
        var booster = new ArrayList<Moment>();
        double back = Math.toRadians(plan.up);
        double side = Math.toRadians(plan.north + 180 + plan.aside);
        double[] home = {Math.cos(back) * Math.cos(side), Math.cos(back) * Math.sin(side), Math.sin(back)};
        for (; height(p) > low || v[2] > 0; i++, t = i * STEP) {
            double since = t - BACK;
            boolean burns = since >= 0 && since < plan.burn;
            int engines = burns ? since < 3 ? 33 : 13 : 0;
            double throttle = (since < 3 ? 0.5 : BACK_POWER) * Math.clamp((plan.burn - since) / STEP, 0, 1);
            double[] to = since < plan.burn ? home : v[2] > 0 ? new double[] {0, 0, 1} : unit(-v[0], -v[1], -v[2]);
            nose = turn(nose, to, since < plan.burn ? 14 : 5);
            if (i % 5 == 0) {
                booster.add(new Moment(t, p.clone(), v.clone(), nose, fuel, engines, burns ? throttle : 0));
            }
            move(p, v, nose, engines * throttle * Flight.ENGINE_VACUUM, engines * throttle * Flight.ENGINE_AIR, Flight.DRY_MASS + fuel, 0, STEP);
            fuel -= engines * throttle * Flight.ENGINE_FLOW * STEP;
        }
        booster.add(new Moment(t, p.clone(), v.clone(), nose, fuel, 0, 0));
        return new Way(together, booster, apart);
    }

    /**
     * The Ship's way to space.
     *
     * @param up the tangent of the angle above the horizon at first
     * @param less how much of it goes away in a second
     * @param speed around the Earth at which the engines go out, m/s
     */
    static List<Moment> ship(Moment apart, double up, double less, double speed) {
        double[] p = apart.p.clone();
        double[] v = apart.v.clone();
        double[] nose = apart.nose;
        for (int k = 0; k < 3; k++) {
            p[k] += nose[k] * (Flight.LENGTH + 20 - 40); // the middle of the Ship
        }
        double fuel = SHIP_FUEL;
        var way = new ArrayList<Moment>();
        double t = apart.time;
        for (int i = 0; fuel > 0; i++, t = apart.time + i * STEP) {
            double[] high = unit(p[0], p[1], p[2] + EARTH);
            double[] turning = cross(AXIS, new double[] {p[0], p[1], p[2] + EARTH});
            double[] go = {v[0] + turning[0], v[1] + turning[1], v[2] + turning[2]};
            if (length(go) >= speed) {
                break;
            }
            double rise = go[0] * high[0] + go[1] * high[1] + go[2] * high[2];
            double[] flat = unit(go[0] - rise * high[0], go[1] - rise * high[1], go[2] - rise * high[2]);
            double angle = Math.atan(up - less * (t - apart.time));
            double[] to = {Math.cos(angle) * flat[0] + Math.sin(angle) * high[0], Math.cos(angle) * flat[1] + Math.sin(angle) * high[1], Math.cos(angle) * flat[2] + Math.sin(angle) * high[2]};
            nose = turn(nose, to, 1);
            double mass = SHIP_DRY + fuel;
            double throttle = Math.min(1, 34 * mass / SHIP_PUSH); // not more than 3.5 g
            if (i % 5 == 0) {
                way.add(new Moment(t, p.clone(), v.clone(), nose, fuel, 6, throttle));
            }
            move(p, v, nose, SHIP_PUSH * throttle, 0, mass, Flight.FACE * 0.4, STEP);
            fuel -= SHIP_FLOW * throttle * STEP;
        }
        way.add(new Moment(t, p.clone(), v.clone(), nose, fuel, 0, 0));
        return way;
    }

    /** On the way around the Earth with the engines off, for so many seconds. */
    static List<Moment> coast(Moment from, double seconds) {
        double[] p = from.p.clone();
        double[] v = from.v.clone();
        var way = new ArrayList<Moment>();
        for (int i = 0; i * STEP <= seconds; i++) {
            if (i % 5 == 0) {
                way.add(new Moment(from.time + i * STEP, p.clone(), v.clone(), from.nose, from.fuel, 0, 0));
            }
            move(p, v, from.nose, 0, 0, SHIP_DRY + from.fuel, 1, STEP);
        }
        return way;
    }

    /** s for one time around the Earth. */
    static double period(Moment m) {
        double[] orbit = orbit(m.p, m.v);
        double half = EARTH + (orbit[0] + orbit[1]) / 2;
        return 2 * Math.PI * Math.sqrt(half * half * half / PULL);
    }

    static final double ENTRY = 120_000; // m, here the way back into the air begins
    private static final double FLAT = 760; // m2 times the coefficient of the belly across the air when it is much faster than sound, guess

    /**
     * How the Ship comes back.
     *
     * @param west m along the ground from the tower to where it begins
     * @param north m to the side
     * @param speed over the ground, m/s
     * @param down degrees below the horizon
     * @param roll degrees that it leans to one side and then to the other, so that the lift does not carry it up again
     */
    record Home(double west, double north, double speed, double down, double roll) {
    }

    /** From the edge of the air to where the pilot takes over, 7 km up. EntrySolve finds the first two numbers. */
    static final double DIVE = 7000; // m, here the pilot of the Ship takes over
    static final Home HOME = new Home(4_983_317.7, 251_838.7, 7390, 1.1, 35);

    static List<Moment> entry(Home home, double start, double low) {
        double angle = home.west / EARTH;
        double side = home.north / EARTH;
        double r = EARTH + ENTRY;
        double[] up = {-Math.sin(angle) * Math.cos(side), Math.sin(side), Math.cos(angle) * Math.cos(side)};
        double[] east = unit(cross(new double[] {0, 1, 0}, up));
        double[] p = {r * up[0], r * up[1], r * up[2] - EARTH};
        double fall = Math.toRadians(home.down);
        double[] v = new double[3];
        for (int k = 0; k < 3; k++) {
            v[k] = home.speed * (Math.cos(fall) * east[k] - Math.sin(fall) * up[k]);
        }
        double[] nose = null;
        var way = new ArrayList<Moment>();
        double t = start;
        for (int i = 0; height(p) > low && i < 60_000; i++, t = start + i * STEP) {
            double speed = length(v);
            double high = height(p);
            double[] to = unit(v);
            up = unit(p[0], p[1], p[2] + EARTH);
            // it looks up along its way, and to the sea when it falls straight down
            double[] ref = {up[0] + 0.25, up[1], up[2]};
            double along = ref[0] * to[0] + ref[1] * to[1] + ref[2] * to[2];
            double[] lift = unit(ref[0] - along * to[0], ref[1] - along * to[1], ref[2] - along * to[2]);
            double[] right = cross(to, lift);
            double roll = Math.toRadians(home.roll) * smooth((speed - 500) / 900) * (1 - 2 * smooth((4900 - speed) / 500));
            double[] over = new double[3];
            for (int k = 0; k < 3; k++) {
                over[k] = Math.cos(roll) * lift[k] + Math.sin(roll) * right[k];
            }
            double attack = Math.toRadians(68 + 22 * smooth((900 - speed) / 600));
            double[] want = new double[3];
            for (int k = 0; k < 3; k++) {
                want[k] = Math.cos(attack) * to[k] + Math.sin(attack) * over[k];
            }
            nose = nose == null ? want : turn(nose, want, 6);
            if (i % 5 == 0) {
                way.add(new Moment(t, p.clone(), v.clone(), nose, Dive.FUEL, 0, 0));
            }
            // the air pushes across the hull
            double sine = Math.sin(attack);
            double mach = speed / 300;
            double area = sine * sine * (Dive.BELLY + (FLAT - Dive.BELLY) * smooth((mach - 0.6) / 0.6));
            double dense = high > 110_000 ? 0 : density(high);
            double push = 0.5 * dense * speed * speed * area / (Dive.DRY_MASS + Dive.FUEL);
            double[] a = fall(p, v);
            for (int k = 0; k < 3; k++) {
                a[k] += push * (-sine * to[k] + Math.cos(attack) * over[k]);
                p[k] += STEP * (v[k] + 0.5 * STEP * a[k]);
                v[k] += STEP * a[k];
            }
        }
        way.add(new Moment(t, p.clone(), v.clone(), nose, Dive.FUEL, 0, 0));
        return way;
    }

    /** Up to 40 km as for the pilot, above that it gets thinner by e every 7 km, near enough. */
    static double density(double height) {
        return height < 40_000 ? Flight.density((float) height) : Flight.density(40_000) * Math.exp((40_000 - height) / 7000);
    }

    /** The height of the highest and the lowest point of the orbit that begins here, m. */
    static double[] orbit(double[] p, double[] v) {
        double[] r = {p[0], p[1], p[2] + EARTH};
        double[] turning = cross(AXIS, r);
        double[] go = {v[0] + turning[0], v[1] + turning[1], v[2] + turning[2]};
        double energy = 0.5 * Math.pow(length(go), 2) - PULL / length(r);
        double half = -PULL / (2 * energy);
        double e = Math.sqrt(Math.max(1 + 2 * energy * Math.pow(length(cross(r, go)) / PULL, 2), 0));
        return new double[] {half * (1 + e) - EARTH, half * (1 - e) - EARTH};
    }

    /** Slow at first, then steadily. */
    private static double ease(double x) {
        double t = Math.clamp(x, 0, 1);
        double soft = 0.15;
        return t < soft ? t * t / (soft * (2 - soft)) : (2 * t - soft) / (2 - soft);
    }
}
