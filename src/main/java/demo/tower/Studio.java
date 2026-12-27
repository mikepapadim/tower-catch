package demo.tower;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArraySet;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jboss.logging.Logger;
import uk.ac.manchester.tornado.api.options.RuntimeFlags;
import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** One thread owns the GPU: it flies the rocket, looks into its futures, and takes the pictures. */
@ApplicationScoped
public class Studio {

    private static final Logger LOG = Logger.getLogger("Tower");
    private static final long MEMORY = 1000L << 20; // bytes of the GPU: leave the rest to others
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int HEAD = 80; // bytes before a picture: what the page needs to draw over it
    private static final long FRAME = 1_000_000_000L / 45; // ns
    static final ZoneId HERE = ZoneId.of("America/Chicago");

    /** @param problem empty, or why there are no pictures */
    public record Status(boolean ready, String problem, String device, double picture, double futures) {
    }

    /** What the page says about the flight. {@code chance} is null while nobody can say. */
    public record News(boolean ship, String stage, double time, double speed, double height, double away, double fuel, String lit, double thrust, double tilt, Double chance, int end, String result, String rival,
            List<Mission.Event> events, Mission.Settings settings, String shot, String rate, String when, double hour, double sun, String sky, double picture, double futures) {
    }

    /** Someone who looks. */
    interface Page {
        boolean ready();

        void picture(byte[] picture);

        void trails(byte[] trails);

        void news(News news);
    }

    private final CopyOnWriteArraySet<Page> pages = new CopyOnWriteArraySet<>();
    private final Queue<Runnable> wishes = new ConcurrentLinkedQueue<>(); // only the GPU thread touches the flight
    private volatile Status status = new Status(false, "", "", 0, 0);
    private volatile boolean open = true;
    private Thread thread;

    private Eye eye;
    private Scene scene;
    private Futures futures;
    private Futures[] both; // of the booster and of the Ship
    private FloatArray[] brains;
    private Mission mission;
    private Director director = new Director();
    private Mission.Settings settings = Mission.Settings.CALM;
    private volatile News latest;
    private Instant liftoff;
    private double chosen = -1; // times the speed of the clock, or -1 for what suits the moment
    private double rate = 1;
    private long seed = System.nanoTime();
    private double gone;
    private double picture;

    void start(@Observes StartupEvent event) {
        thread = Thread.ofPlatform().name("gpu").daemon().start(() -> {
            try {
                run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable e) { // TornadoVM reports a missing GPU as an Error
                LOG.error("no pictures", e);
                status = new Status(false, String.valueOf(e.getMessage()), "", 0, 0);
            }
        });
    }

    void stop(@Observes ShutdownEvent event) throws InterruptedException {
        open = false;
        if (thread != null) {
            thread.join(2000);
        }
    }

    /** What was said last about the flight, or null. */
    News last() {
        return latest;
    }

    Status status() {
        return status;
    }

    void watch(Page page) {
        pages.add(page);
    }

    void leave(Page page) {
        pages.remove(page);
    }

    // what the page asks for

    void settings(Mission.Settings now) {
        wishes.add(() -> {
            settings = now;
            mission.change(now);
        });
    }

    void when(LocalDate date, double hour) {
        wishes.add(() -> liftoff = moment(date, hour));
    }

    void view(Director.Shot shot, double turn, double tilt, double near) {
        wishes.add(() -> {
            director.shot = shot;
            director.turn = turn;
            director.tilt = tilt;
            director.near = near;
        });
    }

    void push(float x, float y) {
        wishes.add(() -> mission.push(x, y));
    }

    void stick(float x, float y, float thrust) {
        wishes.add(() -> {
            mission.stickX = x;
            mission.stickY = y;
            mission.thrust = thrust;
        });
    }

    void rate(double times) {
        wishes.add(() -> chosen = times);
    }

    /** @param from "launch", "staging", "catch", or "yours", which leaves the last kilometres to a person; for the Ship "orbit", "entry" or "dive" */
    void go(String from) {
        wishes.add(() -> begin(from));
    }

    private void begin(String from) {
        boolean yours = from.equals("yours");
        boolean ship = from.equals("orbit") || from.equals("entry") || from.equals("dive");
        futures = both[ship ? 1 : 0];
        futures.chance = Double.NaN;
        if (yours == (settings.pilot() != Mission.Pilots.YOU)) {
            settings = new Mission.Settings(settings.wind(), settings.from(), settings.gusts(), settings.works(), yours ? Mission.Pilots.YOU : Mission.Pilots.NETWORK);
        }
        var start = yours ? new Mission.Settings(settings.wind(), settings.from(), settings.gusts(), settings.works(), Mission.Pilots.NETWORK) : settings;
        mission = new Mission(brains[ship ? 1 : 0], start, ++seed, ship);
        gone = 0;
        scene.clear();
        rate = 1;
        chosen = -1;
        switch (from) {
            case "staging" -> mission.go(128 - Mission.START);
            case "catch" -> mission.go(Mission.LIVE - 4 - Mission.START);
            case "yours" -> {
                mission.go(Mission.LIVE - Mission.START);
                while (mission.state[Flight.Z] > 5000) {
                    mission.go(0.1);
                }
                mission.change(settings);
            }
            case "entry" -> {
                while (!mission.entry() || mission.sinceBack() < 200) {
                    mission.go(1);
                }
            }
            case "dive" -> {
                while (!mission.entry() || mission.time < Mission.DIVE - 3) {
                    mission.go(1);
                }
            }
            default -> { }
        }
    }

    static Instant moment(LocalDate date, double hour) {
        return date.atStartOfDay(HERE).plusSeconds((long) (hour * 3600)).toInstant();
    }

    /** When the Sun is this high in the afternoon of a day, in hours of the clock at the tower. */
    static double evening(LocalDate date, double height) {
        for (double hour = 21.5; hour > 12; hour -= 1 / 30.0) {
            if (Sky.at(moment(date, hour)).sun().height() > height) {
                return hour;
            }
        }
        return 12;
    }

    private void run() throws InterruptedException {
        System.getProperties().putIfAbsent("jitnn.backend", "tornado");
        TornadoRuntimeProvider.setProperty(RuntimeFlags.DEVICE_MEMORY, MEMORY); // before the first plan
        eye = new Eye(new Sky(), WIDTH, HEIGHT);
        scene = new Scene(eye);
        brains = new FloatArray[] {Brain.load("/booster.bin"), Brain.load("/ship.bin")};
        both = new Futures[] {new Futures(brains[0], false), new Futures(brains[1], true)};
        for (var one : both) { // the GPU compiles now, not in the middle of a flight
            one.warm();
        }
        var today = LocalDate.now(HERE);
        liftoff = moment(today, evening(today, 6));
        begin("launch");
        draw(0.02);
        status = new Status(true, "", eye.device(), 0, 0);
        LOG.infof("first picture after %d ms, on %s", Start.millis(), status.device);
        var frame = ByteBuffer.allocate(HEAD + 4 * WIDTH * HEIGHT).order(ByteOrder.LITTLE_ENDIAN);
        long last = System.nanoTime();
        long told = 0;
        long looked = 0;
        while (open) {
            long now = System.nanoTime();
            double seconds = Math.min((now - last) / 1e9, 0.1);
            last = now;
            for (Runnable wish = wishes.poll(); wish != null; wish = wishes.poll()) {
                wish.run();
            }
            if (pages.isEmpty() || pages.stream().noneMatch(Page::ready)) {
                Thread.sleep(pages.isEmpty() ? 50 : 2);
                last = pages.isEmpty() ? System.nanoTime() : last;
                if (pages.isEmpty()) {
                    continue;
                }
            }
            double want = chosen >= 0 ? chosen : pace();
            rate += (want - rate) * Math.min(seconds * 3, 1);
            mission.go(seconds * rate);
            draw(seconds * rate);
            byte[] bytes = pack(frame);
            for (Page page : pages) {
                if (page.ready()) {
                    page.picture(bytes);
                }
            }
            if (mission.state != null && mission.end() == 0 && now - looked > 200_000_000) {
                looked = now;
                byte[] trails = futures.look(mission.state, mission.day, settings.pilot() == Mission.Pilots.HAND);
                pages.forEach(page -> page.trails(trails));
            } else if (mission.state == null) {
                futures.chance = Double.NaN;
            }
            if (now - told > 90_000_000) {
                told = now;
                status = new Status(true, "", status.device, picture, futures.millis);
                var news = news();
                latest = news;
                pages.forEach(page -> page.news(news));
            }
            long rest = FRAME - (System.nanoTime() - now);
            if (rest > 0) {
                Thread.sleep(rest / 1_000_000, (int) (rest % 1_000_000));
            }
        }
        both[0].close();
        both[1].close();
        eye.close();
    }

    /** Dull parts go by faster. */
    private double pace() {
        double t = mission.time;
        if (mission.state != null) {
            return mission.ship && mission.end() == 0 && mission.state[Flight.Z] > 2300 ? 4 : 1;
        }
        if (mission.ship) {
            double since = mission.sinceBack();
            return since > 0 ? since < 230 ? 25 : since < 620 ? 18 : t > Mission.DIVE - 5 ? 4 : 24 : t < 153 ? 1.2 : mission.untilOrbit() > 8 ? 22 : 2.5;
        }
        return t < 16 ? 1 : t < 128 ? 9 : t < 153 ? 1.2 : t < 184 ? 5 : t < Mission.LIVE - 8 ? 14 : 2;
    }

    private void draw(double seconds) {
        var real = mission.main();
        var place = Place.below(real.middle());
        var main = place.pose(real);
        var other = mission.other();
        var sky = Sky.at(liftoff.plusMillis((long) (mission.time * 1000)));
        if (place != Place.TOWER) {
            sky = sky.seen(place.m());
        }
        boolean ship = mission.ship;
        boolean stack = mission.time < Ascent.APART && !ship;
        director.follow(main, stack ? Flight.LENGTH + Shapes.SHIP : ship ? Shapes.SHIP : Flight.LENGTH, mission.time, seconds, mission.state != null, ship);
        scene.place(place);
        scene.eye(director.eye(), director.to(), director.degrees());
        scene.light(sky, Math.max(main.middle()[2], director.eye()[2]));
        if (mission.gone()) {
            gone += seconds;
            double fire = 160 * Math.exp(-gone * 0.9);
            scene.put(0, 3, new double[] {main.middle()[0], main.middle()[1], 32}, new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, fire, 33, 0);
            scene.steam(seconds, 33 * Math.exp(-gone * 0.4), 0, main.middle());
            scene.nothing(1);
        } else {
            put(ship ? 1 : 0, main, ship);
            scene.steam(seconds, place == Place.TOWER ? main.fire() : 0, main.foot()[2], new double[] {0, 0, 0});
            if (other == null) {
                scene.nothing(ship ? 0 : 1);
            } else {
                put(ship ? 0 : 1, place.pose(other), !ship);
            }
        }
        scene.time(mission.time + 100, (int) (System.nanoTime() >> 20), arms());
        long start = System.nanoTime();
        eye.look();
        double took = (System.nanoTime() - start) / 1e6;
        picture = picture == 0 || picture > 50 ? took : 0.95 * picture + 0.05 * took;
    }

    private void put(int which, Mission.Pose pose, boolean ship) {
        float[] s = mission.state;
        double height = pose.middle()[2];
        double speed = Ascent.length(mission.velocity());
        double heat = Math.sqrt(Ascent.density(Math.max(height, 0))) * speed * speed * speed;
        if (ship) {
            scene.put(which, 2, pose.foot(), pose.axes(), pose.fire(), pose.engines(), mission.entry() ? Math.clamp(heat / 2.6e9 - 0.03, 0, 1) : 0, mission.flaps());
        } else {
            boolean live = s != null && !mission.ship;
            boolean back = mission.time > Ascent.APART && height < 60_000 && !mission.ship;
            scene.put(which, 1, pose.foot(), pose.axes(), pose.fire(), pose.engines(), back ? Math.clamp(heat / 1e9 - 0.05, 0, 0.5) : 0, live ? 0.4f * s[Flight.FIN_Y] : 0, live ? -0.4f * s[Flight.FIN_X] : 0,
                    live ? 0.4f * s[Flight.FIN_X] : 0);
        }
    }

    /** How far the arms are open: they close when it is between them. */
    private double arms() {
        if (mission.state == null) {
            return mission.time < 300 ? 0.62 : 0.4;
        }
        if (mission.end() == Flight.CAUGHT) {
            return 0;
        }
        double above = mission.state[Flight.Z] + (mission.ship ? 17 : 30) - Flight.ARMS;
        return 0.4 * Ascent.smooth((above - 2) / 45);
    }

    private byte[] pack(ByteBuffer frame) {
        frame.clear();
        var pose = mission.main();
        double[] middle = Place.below(pose.middle()).point(pose.middle());
        frame.putInt(1);
        for (int k = 0; k < 13; k++) {
            frame.putFloat(eye.view.get(k));
        }
        for (int k = 0; k < 3; k++) {
            frame.putFloat((float) (middle[k] - director.eye()[k]));
        }
        frame.position(HEAD);
        var pixels = frame.asIntBuffer();
        for (int i = 0; i < WIDTH * HEIGHT; i++) {
            pixels.put(i, eye.picture.get(i));
        }
        return frame.array().clone();
    }

    private News news() {
        var pose = mission.main();
        double[] v = mission.velocity();
        double height = Math.max(Ascent.height(pose.foot()) - (mission.time < 0 ? 20 : 0), 0);
        var local = ZonedDateTime.ofInstant(liftoff, HERE);
        var sky = Sky.at(liftoff.plusMillis((long) (mission.time * 1000)));
        String rival = mission.rival == null || mission.rival[Flight.END] == 0 ? "" : Mission.result(mission.rival, mission.day);
        double chance = futures.chance;
        return new News(mission.ship, stage(), mission.time, Ascent.length(v), height, Ascent.EARTH * Math.atan2(Math.hypot(pose.middle()[0], pose.middle()[1]), pose.middle()[2] + Ascent.EARTH), mission.fuel(), lit(pose), pose.fire(),
                Math.toDegrees(Math.acos(Math.clamp(pose.axes()[8], -1, 1))), Double.isNaN(chance) ? null : chance, mission.end(), mission.result(), rival,
                List.copyOf(mission.events()), settings, director.shot.name(), chosen < 0 ? "auto" : String.valueOf(chosen), local.toLocalDate().toString(), local.toLocalTime().toSecondOfDay() / 3600.0,
                sky.sun().height(), above(sky), picture, futures.millis);
    }

    private static String above(Sky.Moment sky) {
        var text = new StringBuilder();
        if (sky.moon().height() > 0) {
            text.append(String.format(Locale.ROOT, "Moon %.0f %% lit", 100 * sky.moon().part()));
        }
        for (var planet : sky.planets()) {
            if (planet.height() > 5 && planet.magnitude() < 1.5) {
                text.append(text.isEmpty() ? "" : ", ").append(planet.name());
            }
        }
        return text.toString();
    }

    private String stage() {
        double t = mission.time;
        if (mission.state != null) {
            return mission.end() == Flight.CAUGHT ? "In the arms" : mission.end() != 0 ? "Not caught" : mission.state[Flight.RING] == 0 ? mission.ship ? "Gliding on its belly" : "Falling back" : "Landing burn";
        }
        if (mission.ship) {
            return mission.entry() ? "Back through the air" : t < Ascent.APART ? "Separation" : mission.untilOrbit() > 0 ? "On the way to orbit" : "In orbit";
        }
        return t < 0 ? "On the pad" : t < Ascent.MECO ? "On the way up" : t < Ascent.BACK ? "Separation" : t < Ascent.BACK + Ascent.BOOK.burn() ? "Burning back" : "Coasting back";
    }

    /** A letter for each engine, 33 or 6: 1 burns, 0 does not, x is broken. */
    private String lit(Mission.Pose pose) {
        var text = new StringBuilder();
        boolean[] works = settings.works();
        if (mission.ship) {
            int most = mission.state == null ? 6 : pose.engines();
            int count = 0;
            for (int i = 0; i < 6; i++) {
                boolean on = pose.fire() > 0.1 && count < most && (mission.state == null || i < 3 && works[i]);
                count += on ? 1 : 0;
                text.append(mission.state != null && i < 3 && !works[i] ? 'x' : on ? '1' : '0');
            }
            return text.toString();
        }
        boolean[] burn = Weather.burning(works, pose.engines() > 13 ? 13 : pose.engines());
        for (int i = 0; i < 33; i++) {
            boolean on = pose.fire() > 0.3 && (i < 13 ? burn[i] : pose.engines() > 13);
            text.append(mission.state != null && i < 13 && !works[i] ? 'x' : on || pose.engines() > 13 && pose.fire() > 0.3 ? '1' : '0');
        }
        return text.toString();
    }
}
