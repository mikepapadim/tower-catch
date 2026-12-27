package demo.tower;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/**
 * The real sky above the tower: 15,597 stars, the Milky Way, and where the Sun, the Moon and five planets are at some moment. The short formulas of the
 * Astronomical Almanac and of Standish at JPL are good to about a third of a degree; the test compares them with JPL Horizons.
 */
final class Sky {

    static final double LAT = 25.996;
    static final double LON = -97.158;
    static final int ACROSS = 360; // cells of one degree, to find stars quickly
    static final int DOWN = 180;
    static final int STAR = 7; // direction, brightness, colour... of one
    static final int MILKY_WIDTH = 2048;
    static final int MILKY_HEIGHT = 1024;
    private static final double TILT = Math.toRadians(23.43928);

    /** A body in the sky. @param to where it is, in the axes of the tower: away over the sea, along the coast, up */
    record Body(String name, double[] to, double magnitude, double part) {

        double height() {
            return Math.toDegrees(Math.asin(to[2]));
        }

        double compass() {
            return (Math.toDegrees(Math.atan2(to[0], to[1])) + 360) % 360;
        }
    }

    record Moment(Body sun, Body moon, List<Body> planets, double[] turn) {

        /** The same sky in other axes. */
        Moment seen(double[] m) {
            return new Moment(seen(sun, m), seen(moon, m), planets.stream().map(p -> seen(p, m)).toList(), times(m, turn));
        }

        private static Body seen(Body b, double[] m) {
            return new Body(b.name, apply(m, b.to), b.magnitude, b.part);
        }
    }

    final FloatArray stars;
    final IntArray first = new IntArray(ACROSS * DOWN + 1);
    final IntArray list;
    final IntArray milky = new IntArray(MILKY_WIDTH * MILKY_HEIGHT);

    Sky() {
        try (var in = Sky.class.getResourceAsStream("/stars.bin"); var map = Sky.class.getResourceAsStream("/milkyway.jpg")) {
            var bytes = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
            int count = bytes.remaining() / 6;
            stars = new FloatArray(STAR * count);
            var cells = new ArrayList<List<Integer>>();
            for (int i = 0; i < ACROSS * DOWN; i++) {
                cells.add(new ArrayList<>(1));
            }
            for (int i = 0; i < count; i++) {
                double ra = (bytes.getShort() & 0xffff) / 65536.0 * 360;
                double dec = bytes.getShort() / 32767.0 * 90;
                double magnitude = bytes.get() / 15.0;
                double[] colour = colour(bytes.get() / 50.0);
                double[] to = direction(ra, dec);
                double flux = Math.pow(10, -0.4 * magnitude);
                for (int k = 0; k < 3; k++) {
                    stars.set(STAR * i + k, (float) to[k]);
                    stars.set(STAR * i + 4 + k, (float) colour[k]);
                }
                stars.set(STAR * i + 3, (float) flux);
                double near = magnitude < 2 ? 0.5 : 0.25; // degrees that its light may reach
                double wide = near / Math.max(Math.cos(Math.toRadians(dec)), 0.02);
                for (int y = cell(dec - near + 90, DOWN); y <= cell(dec + near + 90, DOWN); y++) {
                    int from = (int) Math.floor(ra - wide);
                    int to1 = Math.min((int) Math.floor(ra + wide), from + ACROSS - 1);
                    for (int x = from; x <= to1; x++) {
                        cells.get(y * ACROSS + Math.floorMod(x, ACROSS)).add(i);
                    }
                }
            }
            int sum = 0;
            for (int i = 0; i < cells.size(); i++) {
                first.set(i, sum);
                sum += cells.get(i).size();
            }
            first.set(cells.size(), sum);
            list = new IntArray(sum);
            int at = 0;
            for (var cell : cells) {
                for (int star : cell) {
                    list.set(at++, star);
                }
            }
            var picture = ImageIO.read(map);
            for (int y = 0; y < MILKY_HEIGHT; y++) {
                for (int x = 0; x < MILKY_WIDTH; x++) {
                    milky.set(y * MILKY_WIDTH + x, picture.getRGB(x, y) & 0xffffff);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int cell(double at, int count) {
        return Math.clamp((int) Math.floor(at), 0, count - 1);
    }

    static double[] direction(double ra, double dec) {
        double a = Math.toRadians(ra);
        double d = Math.toRadians(dec);
        return new double[] {Math.cos(d) * Math.cos(a), Math.cos(d) * Math.sin(a), Math.sin(d)};
    }

    /** From the colour index B-V to red, green and blue, by Ballesteros' temperature and a black body, roughly. */
    private static double[] colour(double index) {
        double t = 4600 * (1 / (0.92 * index + 1.7) + 1 / (0.92 * index + 0.62));
        double x = Math.clamp((t - 3000) / 9000, 0, 1);
        double[] c = {1.25 - 0.55 * x, 0.92 + 0.02 * x - 0.35 * (x - 0.4) * (x - 0.4), 0.55 + 0.75 * Math.sqrt(x)};
        double sum = (c[0] + c[1] + c[2]) / 3;
        return new double[] {c[0] / sum, c[1] / sum, c[2] / sum};
    }

    static double days(Instant when) {
        return when.toEpochMilli() / 86_400_000.0 + 2440587.5 - 2451545.0;
    }

    /** Turns directions of the star catalogue (J2000) into the axes of the tower: three rows of three. */
    static double[] turn(double days) {
        double t = days / 36525;
        double[] p = precession(t);
        double hour = Math.toRadians((280.46061837 + 360.98564736629 * days + LON) % 360);
        double lat = Math.toRadians(LAT);
        double[] m = { // of the date, to the axes of the tower
                -Math.sin(hour), Math.cos(hour), 0,
                -Math.sin(lat) * Math.cos(hour), -Math.sin(lat) * Math.sin(hour), Math.cos(lat),
                Math.cos(lat) * Math.cos(hour), Math.cos(lat) * Math.sin(hour), Math.sin(lat)};
        return times(m, p);
    }

    /** The axis of the Earth wanders. After Meeus, Astronomical Algorithms. */
    private static double[] precession(double t) {
        double a = Math.toRadians((2306.2181 * t + 0.30188 * t * t) / 3600);
        double z = Math.toRadians((2306.2181 * t + 1.09468 * t * t) / 3600);
        double b = Math.toRadians((2004.3109 * t - 0.42665 * t * t) / 3600);
        double[] first = {Math.cos(a), -Math.sin(a), 0, Math.sin(a), Math.cos(a), 0, 0, 0, 1};
        double[] second = {Math.cos(b), 0, -Math.sin(b), 0, 1, 0, Math.sin(b), 0, Math.cos(b)};
        double[] third = {Math.cos(z), -Math.sin(z), 0, Math.sin(z), Math.cos(z), 0, 0, 0, 1};
        return times(third, times(second, first));
    }

    private static double[] times(double[] a, double[] b) {
        var c = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < 3; k++) {
                    c[3 * i + j] += a[3 * i + k] * b[3 * k + j];
                }
            }
        }
        return c;
    }

    static double[] apply(double[] m, double[] v) {
        return new double[] {m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2], m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
    }

    private static double[] unit(double[] a) {
        double size = Ascent.length(a);
        return new double[] {a[0] / size, a[1] / size, a[2] / size};
    }

    static Moment at(Instant when) {
        double days = days(when);
        double t = days / 36525;
        double[] turn = turn(days);
        double[] today = times(turn, transpose(precession(t))); // for what is given in the axes of the date

        double[] earth = orbit(EARTH, t);
        double[] sunTo = unit(new double[] {-earth[0], -earth[1], -earth[2]});
        var sun = new Body("Sun", apply(turn, equator(sunTo)), -26.7, 1);

        double lon = 218.32 + 481267.881 * t + 6.29 * sin(135.0 + 477198.87 * t) - 1.27 * sin(259.3 - 413335.36 * t) + 0.66 * sin(235.7 + 890534.22 * t)
                + 0.21 * sin(269.9 + 954397.74 * t) - 0.19 * sin(357.5 + 35999.05 * t) - 0.11 * sin(186.5 + 966404.03 * t);
        double lat = 5.13 * sin(93.3 + 483202.02 * t) + 0.28 * sin(228.2 + 960400.89 * t) - 0.28 * sin(318.3 + 6003.15 * t) - 0.17 * sin(217.6 - 407332.21 * t);
        double near = 0.9508 + 0.0518 * sin(225.0 + 477198.87 * t) + 0.0095 * sin(349.3 - 413335.36 * t) + 0.0078 * sin(325.7 + 890534.22 * t) + 0.0028 * sin(359.9 + 954397.74 * t);
        double far = 1 / Math.sin(Math.toRadians(near)); // in radii of the Earth
        double[] moonTo = apply(today, equator(direction(lon, lat)));
        moonTo = unit(new double[] {moonTo[0] * far, moonTo[1] * far, moonTo[2] * far - 1}); // seen from here, not from the middle of the Earth
        double[] s = sun.to;
        double part = (1 - (moonTo[0] * s[0] + moonTo[1] * s[1] + moonTo[2] * s[2])) / 2;
        var moon = new Body("Moon", moonTo, -12.7 * Math.pow(part, 0.3), part);

        var planets = new ArrayList<Body>();
        for (int i = 0; i < PLANETS.length; i++) {
            double[] p = orbit(PLANETS[i], t);
            double[] from = {p[0] - earth[0], p[1] - earth[1], p[2] - earth[2]};
            double away = Ascent.length(from);
            double r = Ascent.length(p);
            double e = Ascent.length(earth);
            double phase = Math.toDegrees(Math.acos(Math.clamp((r * r + away * away - e * e) / (2 * r * away), -1, 1)));
            double magnitude = 5 * Math.log10(r * away) + switch (i) {
                case 0 -> -0.42 + 0.038 * phase - 0.000273 * phase * phase + 0.000002 * phase * phase * phase;
                case 1 -> -4.40 + 0.0009 * phase + 0.000239 * phase * phase - 0.00000065 * phase * phase * phase;
                case 2 -> -1.52 + 0.016 * phase;
                case 3 -> -9.40 + 0.005 * phase;
                default -> -8.88;
            };
            planets.add(new Body(NAMES[i], apply(turn, equator(unit(from))), magnitude, (1 + Math.cos(Math.toRadians(phase))) / 2));
        }
        return new Moment(sun, moon, planets, turn);
    }

    private static double sin(double degrees) {
        return Math.sin(Math.toRadians(degrees));
    }

    private static double[] transpose(double[] m) {
        return new double[] {m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]};
    }

    /** From the plane of the Earth's way to the plane of its equator. */
    private static double[] equator(double[] v) {
        return new double[] {v[0], Math.cos(TILT) * v[1] - Math.sin(TILT) * v[2], Math.sin(TILT) * v[1] + Math.cos(TILT) * v[2]};
    }

    private static final String[] NAMES = {"Mercury", "Venus", "Mars", "Jupiter", "Saturn"};
    /** E. M. Standish, Keplerian elements for approximate positions of the major planets, 1800 to 2050: values, then their change in a century. */
    private static final double[] EARTH = {1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0, 0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0};
    private static final double[][] PLANETS = {
            {0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593, 0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081},
            {0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255, 0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418},
            {1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891, 0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343},
            {5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909, -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106},
            {9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448, -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794}};

    /** Where a planet is, seen from the Sun, in astronomical units. */
    private static double[] orbit(double[] k, double t) {
        double a = k[0] + k[6] * t;
        double e = k[1] + k[7] * t;
        double tilt = Math.toRadians(k[2] + k[8] * t);
        double mean = Math.toRadians(Math.IEEEremainder(k[3] + k[9] * t - k[4] - k[10] * t, 360));
        double node = Math.toRadians(k[5] + k[11] * t);
        double near = Math.toRadians(k[4] + k[10] * t) - node;
        double x = mean;
        for (int i = 0; i < 8; i++) {
            x -= (x - e * Math.sin(x) - mean) / (1 - e * Math.cos(x));
        }
        double u = a * (Math.cos(x) - e);
        double v = a * Math.sqrt(1 - e * e) * Math.sin(x);
        double cw = Math.cos(near);
        double sw = Math.sin(near);
        double cn = Math.cos(node);
        double sn = Math.sin(node);
        double ci = Math.cos(tilt);
        double si = Math.sin(tilt);
        return new double[] {(cw * cn - sw * sn * ci) * u + (-sw * cn - cw * sn * ci) * v, (cw * sn + sw * cn * ci) * u + (-sw * sn + cw * cn * ci) * v, sw * si * u + cw * si * v};
    }
}
