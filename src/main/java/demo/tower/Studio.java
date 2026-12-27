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
    public record News(String stage, double time, double speed, double height, double away, double fuel, String lit, double thrust, double tilt, Double chance, int end, String result, String rival,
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
    private FloatArray brain;
    private Mission mission;
    private Director director = new Director();
    private Mission.Settings settings = Mission.Settings.CALM;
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

    /** @param from "launch", "staging", "catch", or "yours", which leaves the last kilometres to a person */
    void go(String from) {
        wishes.add(() -> begin(from));
    }

    private void begin(String from) {
        boolean yours = from.equals("yours");
        if (yours == (settings.pilot() != Mission.Pilots.YOU)) {
            settings = new Mission.Settings(settings.wind(), settings.from(), settings.gusts(), settings.works(), yours ? Mission.Pilots.YOU : Mission.Pilots.NETWORK);
        }
        var start = yours ? new Mission.Settings(settings.wind(), settings.from(), settings.gusts(), settings.works(), Mission.Pilots.NETWORK) : settings;
        mission = new Mission(brain, start, ++seed);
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
        brain = Brain.load("/booster.bin");
        futures = new Futures(brain);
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
                pages.forEach(page -> page.news(news));
            }
            long rest = FRAME - (System.nanoTime() - now);
            if (rest > 0) {
                Thread.sleep(rest / 1_000_000, (int) (rest % 1_000_000));
            }
        }
        futures.close();
        eye.close();
    }

    /** Dull parts go by faster. */
    private double pace() {
        double t = mission.time;
        if (mission.state != null) {
            return 1;
        }
        return t < 16 ? 1 : t < 128 ? 9 : t < 153 ? 1.2 : t < 184 ? 5 : t < Mission.LIVE - 8 ? 14 : 2;
    }

    private void draw(double seconds) {
        var booster = mission.booster();
        var ship = mission.ship();
        var sky = Sky.at(liftoff.plusMillis((long) (mission.time * 1000)));
        director.follow(booster, mission.time < Ascent.APART ? Flight.LENGTH + Shapes.SHIP : Flight.LENGTH, mission.time, seconds, mission.state != null);
        scene.eye(director.eye(), director.to(), director.degrees());
        scene.light(sky, Math.max(booster.middle()[2], director.eye()[2]));
        if (mission.gone()) {
            gone += seconds;
            double fire = 160 * Math.exp(-gone * 0.9);
            scene.put(0, 3, new double[] {booster.middle()[0], booster.middle()[1], 32}, new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, fire, 33, 0);
            scene.steam(seconds, 33 * Math.exp(-gone * 0.4), 0, booster.middle());
        } else {
            float[] s = mission.state;
            double speed = Ascent.length(mission.velocity());
            double heat = booster.middle()[2] < 60_000 ? 1e-9 * Flight.density((float) Math.max(booster.middle()[2], 0)) * speed * speed * speed : 0;
            scene.put(0, 1, booster.foot(), booster.axes(), booster.fire(), booster.engines(), mission.time > Ascent.APART && speed > 700 ? Math.min(heat * 1.2, 0.5) : 0,
                    s == null ? 0 : 0.4f * s[Flight.FIN_Y], s == null ? 0 : -0.4f * s[Flight.FIN_X], s == null ? 0 : 0.4f * s[Flight.FIN_X]);
            scene.steam(seconds, booster.fire(), booster.foot()[2], new double[] {0, 0, 0});
        }
        if (ship == null) {
            scene.nothing(1);
        } else {
            scene.put(1, 2, ship.foot(), ship.axes(), ship.fire(), 6, 0, 0.15f, 0.15f, 0.15f, 0.15f);
        }
        scene.time(mission.time + 100, (int) (System.nanoTime() >> 20), arms());
        long start = System.nanoTime();
        eye.look();
        double took = (System.nanoTime() - start) / 1e6;
        picture = picture == 0 || picture > 50 ? took : 0.95 * picture + 0.05 * took;
    }

    /** How far the arms are open: they close when it is between them. */
    private double arms() {
        if (mission.state == null) {
            return mission.time < 300 ? 0.62 : 0.4;
        }
        if (mission.end() == Flight.CAUGHT) {
            return 0;
        }
        double above = mission.state[Flight.Z] + 30 - Flight.ARMS;
        return 0.4 * Ascent.smooth((above - 2) / 45);
    }

    private byte[] pack(ByteBuffer frame) {
        frame.clear();
        frame.putInt(1);
        for (int k = 0; k < 13; k++) {
            frame.putFloat(eye.view.get(k));
        }
        for (int k = 0; k < 3; k++) {
            frame.putFloat((float) (mission.booster().middle()[k] - director.eye()[k]));
        }
        frame.position(HEAD);
        var pixels = frame.asIntBuffer();
        for (int i = 0; i < WIDTH * HEIGHT; i++) {
            pixels.put(i, eye.picture.get(i));
        }
        return frame.array().clone();
    }

    private News news() {
        var pose = mission.booster();
        double[] v = mission.velocity();
        double height = Math.max(Ascent.height(pose.foot()) - (mission.time < 0 ? 20 : 0), 0);
        var local = ZonedDateTime.ofInstant(liftoff, HERE);
        var sky = Sky.at(liftoff.plusMillis((long) (mission.time * 1000)));
        String rival = mission.rival == null || mission.rival[Flight.END] == 0 ? "" : Mission.result(mission.rival, mission.day);
        double chance = futures.chance;
        return new News(stage(), mission.time, Ascent.length(v), height, Math.hypot(pose.middle()[0], pose.middle()[1]), mission.fuel(), lit(pose), pose.fire(),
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
            return mission.end() == Flight.CAUGHT ? "In the arms" : mission.end() != 0 ? "Not caught" : mission.state[Flight.RING] == 0 ? "Falling back" : "Landing burn";
        }
        return t < 0 ? "On the pad" : t < Ascent.MECO ? "On the way up" : t < Ascent.BACK ? "Separation" : t < Ascent.BACK + Ascent.BOOK.burn() ? "Burning back" : "Coasting back";
    }

    /** 33 letters: 1 burns, 0 does not, x is broken. */
    private String lit(Mission.Pose pose) {
        var text = new StringBuilder();
        boolean[] works = settings.works();
        boolean[] burn = Weather.burning(works, pose.engines() > 13 ? 13 : pose.engines());
        for (int i = 0; i < 33; i++) {
            boolean on = pose.fire() > 0.3 && (i < 13 ? burn[i] : pose.engines() > 13);
            text.append(mission.state != null && i < 13 && !works[i] ? 'x' : on || pose.engines() > 13 && pose.fire() > 0.3 ? '1' : '0');
        }
        return text.toString();
    }
}
