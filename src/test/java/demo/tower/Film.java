package demo.tower;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import uk.ac.manchester.tornado.api.options.RuntimeFlags;
import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * Both flights as a film, with the kernels and the pilots of the demo: {@code Film <out.mp4> [first shot] [last shot]}. Not at the speed of the demo, and without
 * the page around it. {@code -Dffmpeg=} says where ffmpeg is.
 */
final class Film {

    private static final int FPS = 30;
    private static final int WIDTH = 2560;
    private static final int HEIGHT = 1440;

    /** From one time to another, in so many seconds of film. NaN as the end: until the catch, and two seconds more. */
    private record Cut(boolean ship, double from, double to, double seconds, Director.Shot shot, double turn, double tilt, double near) {
    }

    private static final Mission.Settings STORMY = new Mission.Settings(13, 110, 6, Wish.works(3, false), Mission.Pilots.NETWORK);
    private static final Mission.Settings BREEZE = new Mission.Settings(9, 110, 3.5f, Wish.works(0, true), Mission.Pilots.NETWORK);
    private static final double BACK = Mission.DIVE - 1018;
    private static final List<Cut> CUTS = List.of(
            new Cut(false, -2, 9, 8, Director.Shot.AUTO, 0, 0, 1),
            new Cut(false, 40, 126, 4, Director.Shot.CHASE, 0, 0, 1),
            new Cut(false, 134, 152, 8, Director.Shot.CHASE, 0, 0, 1),
            new Cut(false, 338, 362, 5, Director.Shot.AUTO, 0, 0, 1),
            new Cut(false, 362, Double.NaN, 1.35, Director.Shot.AUTO, 0, 0, 1),
            new Cut(true, 440, 482, 4, Director.Shot.CHASE, 0, 0, 1),
            new Cut(true, BACK + 330, BACK + 560, 9, Director.Shot.CHASE, 0, 0, 1),
            new Cut(true, Mission.DIVE + 5, Mission.DIVE + 80, 6, Director.Shot.CHASE, 0, 0, 1),
            new Cut(true, Mission.DIVE + 80, Double.NaN, 1.35, Director.Shot.AUTO, 0, 0, 1));

    public static void main(String[] args) throws Exception {
        TornadoRuntimeProvider.setProperty(RuntimeFlags.DEVICE_MEMORY, 4L << 30);
        System.setProperty("jitnn.backend", "tornado");
        int first = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        int last = args.length > 2 ? Integer.parseInt(args[2]) : CUTS.size() - 1;
        var day = LocalDate.of(2026, 12, 27);
        Instant liftoff = Studio.moment(day, Studio.evening(day, Double.parseDouble(System.getProperty("sun", "4"))));
        var font = Font.createFont(Font.TRUETYPE_FONT, new File(System.getProperty("font", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf")));
        var command = List.of(System.getProperty("ffmpeg", "ffmpeg"), "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", WIDTH + "x" + HEIGHT, "-r", "" + FPS, "-i", "-", "-vf", "scale=1920:1080:flags=area", "-c:v",
                "libx264", "-preset", "medium", "-crf", "19", "-pix_fmt", "yuv420p", "-movflags", "+faststart", args[0]);
        var ffmpeg = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var brains = new FloatArray[] {Brain.load("/booster.bin"), Brain.load("/ship.bin")};
        var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        int[] dots = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        var bytes = ByteBuffer.allocate(4 * dots.length).order(ByteOrder.LITTLE_ENDIAN);
        try (var eye = new Eye(new Sky(), WIDTH, HEIGHT); var booster = new Futures(brains[0], false); var ship = new Futures(brains[1], true); var out = ffmpeg.getOutputStream()) {
            var crew = new Crew(eye);
            for (var cut : CUTS.subList(first, last + 1)) {
                var mission = new Mission(brains[cut.ship ? 1 : 0], cut.ship ? BREEZE : STORMY, 7, cut.ship);
                while (mission.time < cut.from - 6) {
                    mission.go(1);
                }
                crew.begin();
                crew.director.shot = cut.shot;
                crew.director.turn = cut.turn;
                crew.director.tilt = cut.tilt;
                crew.director.near = cut.near;
                while (mission.time < cut.from) { // the camera and the steam need a start
                    mission.go(1.0 / FPS);
                    crew.draw(mission, liftoff, 1.0 / FPS);
                }
                boolean open = Double.isNaN(cut.to);
                double step = (open ? cut.seconds : (cut.to - cut.from) / cut.seconds) / FPS;
                byte[] trails = null;
                double chance = Double.NaN;
                int after = 0;
                for (int i = 0; open ? after < 2.5 * FPS : i < cut.seconds * FPS; i++) {
                    double go = mission.end() != 0 ? 1.0 / FPS : step;
                    mission.go(go);
                    crew.draw(mission, liftoff, go);
                    after += mission.end() != 0 ? 1 : 0;
                    var futures = cut.ship ? ship : booster;
                    if (mission.state != null && mission.end() == 0) {
                        if (i % 6 == 0 || trails == null) {
                            trails = futures.look(mission.state, mission.day, false);
                            chance = futures.chance;
                        }
                    } else {
                        trails = null;
                    }
                    for (int k = 0; k < dots.length; k++) { // red comes first there
                        int c = eye.picture.get(k);
                        dots[k] = c << 16 & 0xff0000 | c & 0xff00 | c >> 16 & 0xff;
                    }
                    var pen = image.createGraphics();
                    pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (trails != null) {
                        lines(pen, eye.view, ByteBuffer.wrap(trails).order(ByteOrder.LITTLE_ENDIAN), mission.main().foot()[2]);
                    }
                    words(pen, font, mission, trails == null ? Double.NaN : chance);
                    pen.dispose();
                    bytes.clear();
                    bytes.asIntBuffer().put(dots);
                    out.write(bytes.array());
                }
                System.out.printf("%s until %.0f s: %s%n", cut.ship ? "Ship" : "booster", mission.time, mission.result());
            }
        }
        System.exit(ffmpeg.waitFor());
    }

    private static void lines(Graphics2D pen, FloatArray view, ByteBuffer trails, double foot) {
        int count = trails.getInt(4);
        int points = trails.getInt(8);
        pen.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0, at = 12; i < count; i++, at += 4 + 12 * points) {
            pen.setColor(trails.getFloat(at) == 1 ? new Color(127, 224, 176, 40) : new Color(255, 143, 125, 110));
            var path = new Path2D.Double();
            boolean on = false;
            for (int k = 0; k < points; k++) {
                float z = trails.getFloat(at + 12 + 12 * k);
                if (z > foot + 40) {
                    continue; // behind it already
                }
                double x = trails.getFloat(at + 4 + 12 * k) - view.get(0);
                double y = trails.getFloat(at + 8 + 12 * k) - view.get(1);
                double[] p = new double[3];
                for (int a = 0; a < 3; a++) {
                    int from = new int[] {9, 3, 6}[a]; // forward, right, up
                    p[a] = x * view.get(from) + y * view.get(from + 1) + (z - view.get(2)) * view.get(from + 2);
                }
                if (p[0] < 1) {
                    on = false;
                    continue;
                }
                double s = WIDTH / 2.0 / view.get(12) / p[0];
                double u = WIDTH / 2.0 + p[1] * s;
                double v = HEIGHT / 2.0 - 0.13 * HEIGHT / 2 - p[2] * s;
                if (on) {
                    path.lineTo(u, v);
                } else {
                    path.moveTo(u, v);
                }
                on = true;
            }
            pen.draw(path);
        }
    }

    private static void words(Graphics2D pen, Font font, Mission mission, double chance) {
        long t = (long) Math.floor(Math.abs(mission.time));
        String clock = (mission.time < 0 ? "T-" : "T+") + (t >= 3600 ? "%d:%02d:%02d".formatted(t / 3600, t / 60 % 60, t % 60) : "%d:%02d".formatted(t / 60, t % 60));
        double speed = mission.end() == 0 ? Ascent.length(mission.velocity()) : 0;
        double height = mission.main().middle()[2] + 0;
        var m = mission.main().middle();
        if (Math.hypot(m[0], m[1]) > 1e5) {
            height = Ascent.length(new double[] {m[0], m[1], m[2] + Ascent.EARTH}) - Ascent.EARTH;
        }
        String text = String.format(Locale.ROOT, "%s     %s     %s", clock, speed < 1000 ? "%.0f m/s".formatted(speed) : "%.2f km/s".formatted(speed / 1000), height < 2000 ? "%.0f m".formatted(height) : "%.1f km".formatted(height / 1000));
        pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        write(pen, font.deriveFont(46f), (mission.ship ? "Ship" : "Booster") + (mission.state == null ? "" : mission.ship ? ", wind 9 m/s, gusts" : ", wind 13 m/s, gusts, 3 of 13 landing engines dead"), 90, HEIGHT - 150, 0.75f);
        write(pen, font.deriveFont(62f), text, 90, HEIGHT - 75, 1);
        if (!Double.isNaN(chance)) {
            write(pen, font.deriveFont(62f), chance > 0.9995 ? "100%" : "%.0f%%".formatted(100 * chance), WIDTH - 860, HEIGHT - 75, 1);
            write(pen, font.deriveFont(34f), "of 4,096 possible futures are a catch", WIDTH - 860, HEIGHT - 150, 0.75f);
        }
    }

    private static void write(Graphics2D pen, Font font, String text, int x, int y, float strength) {
        pen.setFont(font);
        pen.setComposite(AlphaComposite.SrcOver.derive(0.55f));
        pen.setColor(Color.BLACK);
        pen.drawString(text, x + 3, y + 3);
        pen.setComposite(AlphaComposite.SrcOver.derive(strength));
        pen.setColor(Color.WHITE);
        pen.drawString(text, x, y);
    }
}
