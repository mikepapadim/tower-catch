package demo.tower;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * One flight from the pad to the arms. Until 25 km on the way back it follows the plan, which was computed before; from there on a pilot flies it live,
 * and everything that the visitor changes counts. Belongs to one thread.
 */
final class Mission {

    enum Pilots {
        NETWORK, HAND, YOU
    }

    /** What the visitor chooses. Wind and gusts in m/s; from where the wind comes in degrees. */
    record Settings(float wind, float from, float gusts, boolean[] works, Pilots pilot) {

        static final Settings CALM = new Settings(5, 110, 1.5f, all(), Pilots.NETWORK);

        private static boolean[] all() {
            var works = new boolean[13];
            Arrays.fill(works, true);
            return works;
        }

        int lost() {
            int lost = 0;
            for (boolean one : works) {
                lost += one ? 0 : 1;
            }
            return lost;
        }
    }

    /** Something that happened, and when. Everything in the words is measured. */
    record Event(double time, String what) {
    }

    /** Where a stage is, for the picture. @param foot its lowest point, m, @param axes its axes, @param middle its centre of mass */
    record Pose(double[] foot, double[] axes, double[] middle, double fire, int engines) {
    }

    static final double START = -5; // s before liftoff
    private static final Ascent.Way WAY = Ascent.fly(Ascent.BOOK, Ascent.HANDOVER);
    static final List<Ascent.Moment> SHIP = Ascent.ship(WAY.apart(), 0.676514, 0.00218649, 7789.67);
    static final double LIVE = WAY.booster().getLast().time(); // s, from here on the pilot flies
    private static final double STACK = 40; // m, from the foot of the rocket to the point that the way up follows
    private static final List<Event> BOOK = book();

    private final FloatArray brain;
    private final FloatArray zeros = new FloatArray(Brain.WEIGHTS);
    private final float[] in = new float[Brain.INPUTS];
    private final float[] one = new float[Brain.NEURONS];
    private final float[] two = new float[Brain.NEURONS];
    private final float[] ask = new float[Flight.ASK];
    private final float[] rivalAsk = new float[Flight.ASK];
    private final List<Event> events = new ArrayList<>();
    private Settings settings;
    private int booked;

    final float[] day;
    float[] state; // null until the pilot flies
    float[] rival; // the network's own flight while a person flies, or null
    double time = START;
    private double left; // s, less than a step
    private int steps;
    private float ring;
    private double since; // s after the end
    private String result = "";
    float thrust = 0; // what the person asks for
    float stickX;
    float stickY;

    Mission(FloatArray brain, Settings settings, long seed) {
        this.brain = brain;
        zeros.init(0);
        day = Weather.day(new SplittableRandom(seed), new Weather.Season(0, 0, 0, 0));
        change(settings);
    }

    /** New wind, engines or pilot, at any moment. */
    void change(Settings now) {
        var before = settings;
        settings = now;
        double to = Math.toRadians(now.from + 180); // on the compass, where the air goes
        day[Flight.WIND_X] = (float) (now.wind * Math.sin(to));
        day[Flight.WIND_Y] = (float) (now.wind * Math.cos(to));
        day[Flight.JET_X] = 15 + 2 * now.wind; // high up it blows to the east
        day[Flight.JET_Y] = day[Flight.WIND_Y];
        day[Flight.GUSTS] = now.gusts;
        Weather.engines(day, now.works);
        if (before != null && state != null && state[Flight.END] == 0) {
            if (now.lost() > before.lost()) {
                say("%d of the 13 landing engines are out".formatted(now.lost()));
            }
            if (now.pilot != before.pilot) {
                rival = now.pilot == Pilots.YOU ? state.clone() : null;
                thrust = state[Flight.THRUST];
                say(switch (now.pilot) {
                    case YOU -> "You fly";
                    case HAND -> "The pilot by hand flies";
                    default -> "The network flies";
                });
            }
        }
    }

    Settings settings() {
        return settings;
    }

    /** A gust from the hand of the visitor, m/s. */
    void push(float x, float y) {
        if (state == null || state[Flight.END] != 0) {
            return;
        }
        day[Flight.PUSH_X] = x;
        day[Flight.PUSH_Y] = y;
        day[Flight.PUSH_AT] = state[Flight.TIME] + 1;
        say("A gust of %.0f m/s".formatted(Math.hypot(x, y)));
    }

    List<Event> events() {
        return events;
    }

    private void say(String what) {
        events.add(new Event(time, what));
    }

    /** Goes on by so many seconds. */
    void go(double seconds) {
        double to = time + seconds;
        if (state == null) {
            double until = Math.min(to, LIVE);
            while (booked < BOOK.size() && BOOK.get(booked).time <= until) {
                events.add(BOOK.get(booked++));
            }
            time = until;
            if (to < LIVE) {
                return;
            }
            state = Weather.start(WAY.booster().getLast());
            say(settings.pilot == Pilots.HAND ? "The pilot by hand takes over at 25 km" : "The network takes over at 25 km");
        }
        left += to - time;
        while (left >= Flight.STEP) {
            left -= Flight.STEP;
            time += Flight.STEP;
            step();
        }
    }

    private void step() {
        if (state[Flight.END] != 0) {
            since += Flight.STEP;
            rest();
            return;
        }
        if (steps % Flight.THINK == 0) {
            think(state, settings.pilot, ask);
            if (rival != null) {
                think(rival, Pilots.NETWORK, rivalAsk);
            }
        }
        steps++;
        Flight.step(state, day, ask);
        Flight.judge(state, day);
        if (rival != null && rival[Flight.END] == 0) {
            Flight.step(rival, day, rivalAsk);
            Flight.judge(rival, day);
        }
        if (state[Flight.RING] != ring) {
            if (ring == 0) {
                say("Landing burn at %,.0f m and %.0f m/s".formatted(foot(state)[2], speed()));
            } else {
                say("%.0f engines are enough".formatted(state[Flight.RING]));
            }
            ring = state[Flight.RING];
        }
        if (state[Flight.END] != 0) {
            result = result(state, day);
            say(result);
        }
    }

    private void think(float[] s, Pilots pilot, float[] ask) {
        switch (pilot) {
            case NETWORK -> {
                Brain.see(s, day, in);
                Brain.think(brain, zeros, Brain.NEURONS, 0, 0, in, one, two, ask);
            }
            case HAND -> Pilot.classic(s, day, Pilot.NUMBERS, ask);
            case YOU -> Pilot.yours(s, day, Pilot.NUMBERS, ask, thrust, stickX, stickY);
        }
    }

    /** After the end: it hangs in the arms, or it falls. */
    private void rest() {
        if (state[Flight.END] == Flight.CAUGHT) {
            float calm = 1 - 1.5f * Flight.STEP;
            state[Flight.THRUST] *= 1 - 4 * Flight.STEP;
            state[Flight.Z] += (Flight.ARMS - Flight.FINS + Flight.middle(day[Flight.DRY], state[Flight.FUEL]) - state[Flight.Z]) * 2 * Flight.STEP;
            for (int k : new int[] {Flight.QX, Flight.QY, Flight.QZ}) {
                state[k] *= calm;
            }
            state[Flight.QW] = (float) Math.sqrt(1 - state[Flight.QX] * state[Flight.QX] - state[Flight.QY] * state[Flight.QY] - state[Flight.QZ] * state[Flight.QZ]);
        } else if (!gone()) {
            float end = state[Flight.END];
            Arrays.fill(ask, 0);
            state[Flight.FUEL] = Math.min(state[Flight.FUEL], 0.1f);
            Flight.step(state, day, ask);
            state[Flight.END] = end;
        }
    }

    /** It has hit the ground. */
    boolean gone() {
        return state != null && state[Flight.END] != 0 && state[Flight.END] != Flight.CAUGHT && (foot(state)[2] <= 0 || state[Flight.Z] < 25);
    }

    int end() {
        return state == null ? 0 : (int) state[Flight.END];
    }

    double sinceEnd() {
        return since;
    }

    String result() {
        return result;
    }

    static String result(float[] s, float[] day) {
        float up = Flight.FINS - Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
        double px = s[Flight.X] + up * 2 * (s[Flight.QX] * s[Flight.QZ] + s[Flight.QW] * s[Flight.QY]);
        double py = s[Flight.Y] + up * 2 * (s[Flight.QY] * s[Flight.QZ] - s[Flight.QW] * s[Flight.QX]);
        double beside = Math.hypot(px, py);
        return switch ((int) s[Flight.END]) {
            case Flight.CAUGHT -> String.format(Locale.ROOT, "Caught: %.1f m from the middle, %.1f m/s down, %.0f t of fuel left", beside, -s[Flight.VZ], s[Flight.FUEL] / 1000);
            case Flight.MISSED -> beside > 3.5 ? String.format(Locale.ROOT, "Missed: %.0f m beside the arms, %.0f m/s down", beside, -s[Flight.VZ])
                    : String.format(Locale.ROOT, "Missed: it comes with %.1f m/s down and %.1f m/s sideways, too much for the arms", -s[Flight.VZ], Math.hypot(s[Flight.VX], s[Flight.VY]));
            case Flight.TOWER -> "It hits the tower";
            case Flight.GROUND -> "It hits the ground";
            case Flight.LOST -> "Lost: it turned over, or the air broke it";
            default -> "";
        };
    }

    private double speed() {
        return Ascent.length(new double[] {state[Flight.VX], state[Flight.VY], state[Flight.VZ]});
    }

    private static double[] foot(float[] s) {
        return new double[] {s[Flight.X], s[Flight.Y], s[Flight.Z] - 25};
    }

    // where everything is

    static Ascent.Moment at(List<Ascent.Moment> way, double time) {
        double place = Math.clamp((time - way.getFirst().time()) / 0.25, 0, way.size() - 1);
        int i = Math.min((int) place, way.size() - 2);
        var a = way.get(i);
        var b = way.get(i + 1);
        double part = Math.clamp((time - a.time()) / Math.max(b.time() - a.time(), 1e-9), 0, 1);
        var p = new double[3];
        var v = new double[3];
        var n = new double[3];
        for (int k = 0; k < 3; k++) {
            p[k] = a.p()[k] + part * (b.p()[k] - a.p()[k]);
            v[k] = a.v()[k] + part * (b.v()[k] - a.v()[k]);
            n[k] = a.nose()[k] + part * (b.nose()[k] - a.nose()[k]);
        }
        return new Ascent.Moment(time, p, v, n, a.fuel() + part * (b.fuel() - a.fuel()), a.engines(), a.throttle());
    }

    /** What flies on the plan at this moment. */
    Ascent.Moment planned() {
        return time < Ascent.APART ? at(WAY.together(), Math.max(time, 0)) : at(WAY.booster(), time);
    }

    Pose booster() {
        if (state != null) {
            return pose(state, day, left);
        }
        var m = planned();
        double fire = m.engines() * m.throttle();
        if (time < 0) {
            fire = time > -2.5 ? 33 * 0.9 * Ascent.smooth((time + 2.5) / 2) : 0;
        }
        // on the way up the point is the middle of the whole rocket, later that of the booster
        double up = STACK + (Flight.middle(Flight.DRY_MASS, (float) m.fuel()) - STACK) * Ascent.smooth((time - Ascent.APART) / 20);
        double[] axes = Scene.axes(m.nose());
        double[] foot = {m.p()[0] - up * axes[6], m.p()[1] - up * axes[7], m.p()[2] - up * axes[8]};
        return new Pose(foot, axes, m.p(), fire, m.engines());
    }

    static Pose pose(float[] s, float[] day, double left) {
        double[] axes = Scene.axes(s[Flight.QW], s[Flight.QX], s[Flight.QY], s[Flight.QZ]);
        double up = Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
        double ahead = s[Flight.END] == 0 ? left : 0;
        double[] p = {s[Flight.X] + ahead * s[Flight.VX], s[Flight.Y] + ahead * s[Flight.VY], s[Flight.Z] + ahead * s[Flight.VZ]};
        double[] foot = {p[0] - up * axes[6], p[1] - up * axes[7], p[2] - up * axes[8]};
        return new Pose(foot, axes, p, s[Flight.THRUST], (int) s[Flight.RING]);
    }

    /** The Ship on top, and on its own way until it is too far to be seen. */
    Pose ship() {
        if (time < Ascent.APART) {
            var b = booster();
            double[] foot = b.foot.clone();
            for (int k = 0; k < 3; k++) {
                foot[k] += Flight.LENGTH * b.axes[6 + k];
            }
            return new Pose(foot, b.axes, foot, time > Ascent.MECO + 0.5 ? 6 * Ascent.smooth((time - Ascent.MECO - 0.5) / 1.5) : 0, 6);
        }
        if (time > 200) {
            return null;
        }
        var m = at(SHIP, time);
        double[] axes = Scene.axes(m.nose());
        double[] foot = {m.p()[0] - 20 * axes[6], m.p()[1] - 20 * axes[7], m.p()[2] - 20 * axes[8]};
        return new Pose(foot, axes, m.p(), 6 * m.throttle(), 6);
    }

    double[] velocity() {
        return state == null ? time < 0 ? new double[3] : planned().v() : state[Flight.END] == Flight.CAUGHT ? new double[3] : new double[] {state[Flight.VX], state[Flight.VY], state[Flight.VZ]};
    }

    double fuel() {
        return state == null ? planned().fuel() : state[Flight.FUEL];
    }

    /** The events until the pilot takes over, from the computed way. */
    private static List<Event> book() {
        var book = new ArrayList<Event>();
        book.add(new Event(0, "Liftoff with 33 engines"));
        double most = 0;
        Event max = null;
        for (var m : WAY.together()) {
            double dynamic = 0.5 * Flight.density((float) m.height()) * m.speed() * m.speed();
            if (dynamic > most) {
                most = dynamic;
                max = new Event(m.time(), String.format(Locale.ROOT, "The air pushes hardest: %.0f kPa at %.1f km", dynamic / 1000, m.height() / 1000));
            }
        }
        book.add(max);
        var apart = WAY.apart();
        book.add(new Event(Ascent.MECO, String.format(Locale.ROOT, "Engines off at %.0f km and %,.0f m/s", apart.height() / 1000, apart.speed())));
        book.add(new Event(Ascent.APART, "The Ship lights its engines and leaves"));
        book.add(new Event(Ascent.BACK, "The booster turns and burns back"));
        book.add(new Event(Ascent.BACK + Ascent.BOOK.burn(), String.format(Locale.ROOT, "End of the burn back, after %.0f s", Ascent.BOOK.burn())));
        var top = WAY.booster().stream().max(java.util.Comparator.comparingDouble(Ascent.Moment::height)).orElseThrow();
        book.add(new Event(top.time(), String.format(Locale.ROOT, "Highest point: %.0f km", top.height() / 1000)));
        return book;
    }
}
