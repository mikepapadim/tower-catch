package demo.tower;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** Against JPL Horizons, asked on 27 December 2026 for 26.0 N 97.158 W, without the air. */
class SkyTest {

    private static final Map<String, double[][]> JPL = Map.of( // compass and height at the two moments
            "Sun", new double[][] {{256.662316, -29.302755}, {54.939497, -14.685706}},
            "Moon", new double[][] {{63.958385, -26.163670}, {194.231369, 51.829591}},
            "Mercury", new double[][] {{255.846432, -32.248568}, {50.593687, -27.435518}},
            "Venus", new double[][] {{299.830598, -69.015814}, {22.352752, -46.144253}},
            "Mars", new double[][] {{57.305709, -31.005822}, {75.297427, 18.154030}},
            "Jupiter", new double[][] {{63.462076, -19.395828}, {43.476757, -29.782824}},
            "Saturn", new double[][] {{222.152560, 57.891063}, {121.652353, 52.440993}});

    @Test
    void bodiesAreWhereJplSaysTheyAre() {
        String[] moments = {"2026-12-28T02:00:00Z", "2026-07-04T10:30:00Z"};
        for (int i = 0; i < 2; i++) {
            var sky = Sky.at(Instant.parse(moments[i]));
            for (var body : Stream.concat(Stream.of(sky.sun(), sky.moon()), sky.planets().stream()).toList()) {
                double[] jpl = JPL.get(body.name())[i];
                double[] there = towards(jpl[0], jpl[1]);
                double off = Math.toDegrees(Math.acos(Math.min(1, there[0] * body.to()[0] + there[1] * body.to()[1] + there[2] * body.to()[2])));
                System.out.printf("%s %s off by %.3f degrees%n", moments[i], body.name(), off);
                assertTrue(off < (body.name().equals("Moon") ? 0.4 : 0.1), body.name() + " is off by " + off);
            }
        }
    }

    private static double[] towards(double compass, double height) {
        double c = Math.toRadians(compass);
        double h = Math.toRadians(height);
        return new double[] {Math.cos(h) * Math.sin(c), Math.cos(h) * Math.cos(c), Math.sin(h)};
    }

    /** Ten bright stars of the catalogue file, against their published places (J2000). */
    @Test
    void starsAreWhereTheyShouldBe() {
        double[][] known = {{101.2872, -16.7161, -1.46}, {95.9880, -52.6957, -0.74}, {213.9153, 19.1824, -0.05}, {279.2347, 38.7837, 0.03}, {79.1723, 45.9980, 0.08}, {78.6345, -8.2016, 0.13},
                {88.7929, 7.4071, 0.50}, {297.6958, 8.8683, 0.76}, {68.9802, 16.5093, 0.86}, {37.9546, 89.2641, 1.98}}; // Sirius, Canopus, Arcturus, Vega, Capella, Rigel, Betelgeuse, Altair, Aldebaran, Polaris
        var sky = new Sky();
        for (double[] star : known) {
            double[] to = Sky.direction(star[0], star[1]);
            double brightest = 0; // some are double, and both are in the catalogue
            for (int i = 0; i < sky.stars.getSize() / Sky.STAR; i++) {
                double close = to[0] * sky.stars.get(Sky.STAR * i) + to[1] * sky.stars.get(Sky.STAR * i + 1) + to[2] * sky.stars.get(Sky.STAR * i + 2);
                if (Math.toDegrees(Math.acos(Math.min(close, 1))) < 0.03) {
                    brightest = Math.max(brightest, sky.stars.get(Sky.STAR * i + 3));
                }
            }
            assertTrue(brightest > 0, "a star at " + star[0]);
            assertEquals(star[2], -2.5 * Math.log10(brightest), 0.2);
        }
    }

    /** Polaris stands as high as the tower lies north, always, and close to north. */
    @Test
    void polarisShowsNorth() {
        for (int hour = 0; hour < 24; hour += 6) {
            double[] to = Sky.apply(Sky.turn(Sky.days(Instant.parse("2026-12-28T00:00:00Z")) + hour / 24.0), Sky.direction(37.9546, 89.2641));
            assertEquals(Sky.LAT, Math.toDegrees(Math.asin(to[2])), 0.7);
            assertEquals(0, Math.toDegrees(Math.atan2(to[0], to[1])), 0.8);
        }
    }
}
