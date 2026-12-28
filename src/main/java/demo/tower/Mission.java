package demo.tower;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * One flight to the arms: of the booster from the pad, or of the Ship from the separation to orbit and back. High up it follows the plan, which was
 * computed before; the last 25 or 7 km a pilot flies live, and everything that the visitor changes counts. Belongs to one thread.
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
    private static final double IN_ORBIT = SHIP.getLast().time();
    private static final List<Ascent.Moment> ORBIT = Ascent.coast(SHIP.getLast(), 20);
    private static final int ORBITS = 16; // then the Earth has turned the tower under its way again
    private static final double BACK = IN_ORBIT + ORBITS * Ascent.period(SHIP.getLast()); // s, when it reaches the air again
    private static final List<Ascent.Moment> ENTRY = Ascent.entry(Ascent.HOME, BACK, Ascent.DIVE);
    static final double DIVE = ENTRY.getLast().time(); // s, from here on the pilot flies the Ship
    private static final List<Event> SHIP_BOOK = shipBook();
    private static final float REACH = 5; // m/s, how fast a key moves the point that it flies to
    private static final double STACK = 40; // m, from the foot of the rocket to the point that the way up follows
    private static final List<Event> BOOK = book();

    final boolean ship;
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
    float thrust; // what the person asks for: 1 brakes, -1 sinks faster
    float stickX;
    float stickY;
    float toX; // where the person wants it, in m from the middle of the arms
    float toY;

    Mission(FloatArray brain, Settings settings, long seed, boolean ship) {
        this.brain = brain;
        this.ship = ship;
        zeros.init(0);
        day = Weather.day(new SplittableRandom(seed), new Weather.Season(0, 0, 0, 0), ship);
        time = ship ? Ascent.MECO - 3 : START;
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
        if (ship) {
            Weather.shipEngines(day, now.works);
        } else {
            Weather.engines(day, now.works);
        }
        if (before != null && state != null && state[Flight.END] == 0) {
            if (now.lost() > before.lost()) {
                say("An engine is out");
            }
            if (now.pilot != before.pilot) {
                rival = now.pilot == Pilots.YOU ? state.clone() : null;
                thrust = 0;
                toX = state[Flight.X] + 2 * state[Flight.VX];
                toY = state[Flight.Y] + 2 * state[Flight.VY];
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
            var book = ship ? SHIP_BOOK : BOOK;
            double live = ship ? DIVE : LIVE;
            if (ship && time < BACK && to > IN_ORBIT + 18) {
                to = BACK + (to - IN_ORBIT - 18); // nobody wants to wait for a day
            }
            double until = Math.min(to, live);
            while (booked < book.size() && book.get(booked).time <= until) {
                events.add(book.get(booked++));
            }
            time = until;
            if (to < live) {
                return;
            }
            state = ship ? Weather.dive() : Weather.start(WAY.booster().getLast());
            say("The %s takes over at %d km".formatted(settings.pilot == Pilots.HAND ? "pilot by hand" : "network", ship ? 7 : 25));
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
        }
        rival(steps);
        steps++;
        Craft.step(state, day, ask);
        Craft.judge(state, day);
        if (state[Flight.RING] != ring) {
            if (ring == 0) {
                say((ship ? "Engines on, to turn upright: %,.0f m, %.0f m/s" : "Landing burn at %,.0f m and %.0f m/s").formatted(foot(state)[2], speed()));
            } else {
                say(state[Flight.RING] == 1 ? "One engine is enough" : "%.0f engines are enough".formatted(state[Flight.RING]));
            }
            ring = state[Flight.RING];
        }
        if (state[Flight.END] != 0) {
            result = result(state, day);
            say(result);
            for (int i = steps; rival != null && rival[Flight.END] == 0; i++) { // the network flies its own to the end
                rival(i);
            }
        }
    }

    /** To the moment when three engines are left, a few hundred metres above the arms: from there a person can fly it. */
    void toThree() {
        go(LIVE - START);
        while (state[Flight.RING] != 3 && end() == 0) {
            go(0.05);
        }
    }

    private void rival(int i) {
        if (rival == null || rival[Flight.END] != 0) {
            return;
        }
        if (i % Flight.THINK == 0) {
            think(rival, Pilots.NETWORK, rivalAsk);
        }
        Flight.step(rival, day, rivalAsk);
        Flight.judge(rival, day);
    }

    private void think(float[] s, Pilots pilot, float[] ask) {
        switch (pilot) {
            case NETWORK -> {
                Craft.see(s, day, in);
                Brain.think(brain, zeros, Brain.NEURONS, 0, 0, in, one, two, ask);
            }
            case HAND -> Craft.classic(s, day, ship ? Dive.NUMBERS : Pilot.NUMBERS, ask);
            case YOU -> {
                toX = Math.clamp(toX + stickX * REACH * Flight.THINK * Flight.STEP, -40, 40);
                toY = Math.clamp(toY + stickY * REACH * Flight.THINK * Flight.STEP, -40, 40);
                Pilot.yours(s, day, Pilot.NUMBERS, ask, thrust, toX, toY);
            }
        }
    }

    /** After the end: it hangs in the arms, or it falls. */
    private void rest() {
        if (state[Flight.END] == Flight.CAUGHT) {
            float calm = 1 - 1.5f * Flight.STEP;
            state[Flight.THRUST] *= 1 - 4 * Flight.STEP;
            state[Flight.Z] += (Flight.ARMS - pins() + Craft.middle(state, day) - state[Flight.Z]) * 2 * Flight.STEP;
            for (int k : new int[] {Flight.QX, Flight.QY, Flight.QZ}) {
                state[k] *= calm;
            }
            state[Flight.QW] = (float) Math.sqrt(1 - state[Flight.QX] * state[Flight.QX] - state[Flight.QY] * state[Flight.QY] - state[Flight.QZ] * state[Flight.QZ]);
        } else if (!gone()) {
            float end = state[Flight.END];
            Arrays.fill(ask, 0);
            state[Flight.FUEL] = Math.min(state[Flight.FUEL], 0.1f);
            Craft.step(state, day, ask);
            state[Flight.END] = end;
        }
    }

    private float pins() {
        return ship ? Dive.PINS : Flight.FINS;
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
        float up = (Craft.ship(day) ? Dive.PINS : Flight.FINS) - Craft.middle(s, day);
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
        if (time < Ascent.APART) {
            return at(WAY.together(), Math.max(time, 0));
        }
        return !ship ? at(WAY.booster(), time) : time < IN_ORBIT ? at(SHIP, time) : time < BACK ? at(ORBIT, time) : at(ENTRY, time);
    }

    /** What the camera follows. */
    Pose main() {
        return ship ? ship() : booster();
    }

    /** The other stage while it is near, or null. */
    Pose other() {
        return ship ? time < 175 ? booster() : null : ship();
    }

    /** From 0 to 1: how the flaps of the Ship are folded, two in front and two at the back. */
    float[] flaps() {
        if (state == null || !ship) {
            float rest = time > BACK ? 0.35f : 0.15f;
            return new float[] {rest, rest, rest, rest};
        }
        float x = 0.3f * state[Flight.FIN_X];
        float y = 0.25f * state[Flight.FIN_Y];
        float all = state[Flight.RING] == 0 ? 0.45f : 1.1f;
        return new float[] {all - x - y, all - x + y, all + x - y, all + x + y};
    }

    Pose booster() {
        if (state != null) {
            return pose(state, day, left);
        }
        var m = time < Ascent.APART ? at(WAY.together(), Math.max(time, 0)) : at(WAY.booster(), time);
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
        double up = Craft.middle(s, day);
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
        if (ship && state != null) {
            return pose(state, day, left);
        }
        if (!ship && time > 200) {
            return null;
        }
        var m = ship ? planned() : at(SHIP, time);
        double[] axes = time < BACK ? Scene.axes(m.nose()) : belly(m);
        double[] foot = {m.p()[0] - 20 * axes[6], m.p()[1] - 20 * axes[7], m.p()[2] - 20 * axes[8]};
        return new Pose(foot, axes, m.p(), m.engines() * m.throttle(), m.engines());
    }

    /** On the way back the belly looks to where it flies. */
    private static double[] belly(Ascent.Moment m) {
        double[] n = Ascent.unit(m.nose());
        double along = m.v()[0] * n[0] + m.v()[1] * n[1] + m.v()[2] * n[2];
        double[] x = Ascent.unit(m.v()[0] - along * n[0], m.v()[1] - along * n[1], m.v()[2] - along * n[2]);
        double[] y = Ascent.cross(n, x);
        return new double[] {x[0], x[1], x[2], y[0], y[1], y[2], n[0], n[1], n[2]};
    }

    double[] velocity() {
        return state == null ? time < 0 ? new double[3] : planned().v() : state[Flight.END] == Flight.CAUGHT ? new double[3] : new double[] {state[Flight.VX], state[Flight.VY], state[Flight.VZ]};
    }

    double fuel() {
        return state == null ? planned().fuel() : state[Flight.FUEL];
    }

    private static List<Event> shipBook() {
        var book = new ArrayList<Event>();
        var up = SHIP.getLast();
        double[] orbit = Ascent.orbit(up.p(), up.v());
        book.add(new Event(Ascent.APART, "The Ship lights its engines and leaves"));
        book.add(new Event(IN_ORBIT, String.format(Locale.ROOT, "Engines off: in orbit, %.0f to %.0f km high", orbit[1] / 1000, orbit[0] / 1000)));
        book.add(new Event(BACK, String.format(Locale.ROOT, "%d orbits later: back into the air at 120 km", ORBITS)));
        double most = 0;
        double hard = 0;
        Event hot = null;
        Event brake = null;
        Event sound = null;
        for (int i = 1; i < ENTRY.size() - 1; i++) {
            var m = ENTRY.get(i);
            double heat = Math.sqrt(Ascent.density(m.height())) * Math.pow(m.speed(), 3);
            double g = (ENTRY.get(i - 1).speed() - m.speed()) / 0.25 / 9.81;
            if (heat > most) {
                most = heat;
                hot = new Event(m.time(), String.format(Locale.ROOT, "Hottest: %.0f km high, still %.1f km/s", m.height() / 1000, m.speed() / 1000));
            }
            if (g > hard) {
                hard = g;
                brake = new Event(m.time(), String.format(Locale.ROOT, "The air brakes hardest, with %.1f g", g));
            }
            if (sound == null && m.speed() < 20.0468 * Math.sqrt(Flight.temperature((float) m.height()))) {
                sound = new Event(m.time(), String.format(Locale.ROOT, "Slower than sound, at %.0f km", m.height() / 1000));
            }
        }
        book.add(hot);
        book.add(brake);
        book.add(sound);
        book.sort(java.util.Comparator.comparingDouble(Event::time));
        return book;
    }

    boolean entry() {
        return ship && state == null && time >= BACK;
    }

    /** s since it met the air again. */
    double sinceBack() {
        return time - BACK;
    }

    double untilOrbit() {
        return IN_ORBIT - time;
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
