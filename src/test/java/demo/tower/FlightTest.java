package demo.tower;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Against formulas and tables, not against itself. */
class FlightTest {

    private static float[] still(float z) {
        var s = new float[Flight.STATE];
        s[Flight.Z] = z;
        s[Flight.QW] = 1;
        return s;
    }

    private static float[] noAir() {
        var day = new float[Flight.DAY];
        day[Flight.DRY] = Flight.DRY_MASS;
        day[Flight.PUSH_AT] = -1000;
        day[Flight.DRAG] = 1;
        day[Flight.POWER] = 1;
        var works = new boolean[13];
        java.util.Arrays.fill(works, true);
        Weather.engines(day, works);
        return day;
    }

    /** US Standard Atmosphere 1976, by geopotential height. */
    @Test
    void airIsTheStandardAtmosphere() {
        float[][] table = {{0, 101325, 1.2250f}, {5000, 54020, .73612f}, {11000, 22632, .36392f}, {15000, 12045, .19367f}, {20000, 5474.9f, .08803f}, {30000, 1171.9f, .018012f}, {40000, 277.52f, .0038510f}};
        for (float[] row : table) {
            assertEquals(row[1], 101325 * Flight.pressure(row[0]), 0.006 * row[1], "pressure at " + row[0]);
            assertEquals(row[2], Flight.density(row[0]), 0.006 * row[2], "density at " + row[0]);
        }
    }

    @Test
    void fallsAsGalileoSays() {
        var s = still(2000);
        var day = noAir();
        for (int i = 0; i < 500; i++) {
            Flight.step(s, day, new float[Flight.ASK]);
        }
        assertEquals(2000 - 0.5 * Flight.gravity(1750) * 100, s[Flight.Z], 0.1);
        assertEquals(-Flight.gravity(1750) * 10, s[Flight.VZ], 0.02);
        double east = 2 * 7.292e-5 * Math.cos(Math.toRadians(26)) * 9.79 * 1000 / 6; // Coriolis: what falls lands to the east
        assertEquals(east, s[Flight.X], 0.02 * east);
    }

    /** Tsiolkovsky, high up where the engines feel no air. */
    @Test
    void burnsAsTheRocketEquationSays() {
        var s = still(90_000);
        s[Flight.FUEL] = 60_000;
        var day = noAir();
        var ask = new float[Flight.ASK];
        ask[Flight.ASK_THRUST] = 13;
        double fall = 0;
        for (int i = 0; i < 250; i++) {
            fall += Flight.gravity(s[Flight.Z]) * Flight.STEP;
            Flight.step(s, day, ask);
        }
        double full = Flight.DRY_MASS + 60_000;
        double now = Flight.DRY_MASS + s[Flight.FUEL];
        double speed = 350 * 9.80665 * Math.log(full / now) - fall;
        assertTrue(now < full - 40_000, "it burned");
        assertEquals(speed, s[Flight.VZ], 0.005 * speed);
    }

    @Test
    void keepsItsSpinInEmptySpace() {
        var s = still(500_000);
        s[Flight.WX] = 0.3f;
        s[Flight.WY] = 0.1f;
        s[Flight.WZ] = 0.5f;
        var day = noAir();
        double[] before = spin(s);
        for (int i = 0; i < 3000; i++) {
            Flight.step(s, day, new float[Flight.ASK]);
        }
        double[] after = spin(s);
        double size = Math.sqrt(before[0] * before[0] + before[1] * before[1] + before[2] * before[2]);
        for (int k = 0; k < 3; k++) {
            assertEquals(before[k], after[k], 0.02 * size);
        }
    }

    private static double[] spin(float[] s) {
        double still = 1.25e8;
        double round = Flight.DRY_MASS * Flight.RADIUS * Flight.RADIUS * 0.9;
        double[] body = {still * s[Flight.WX], still * s[Flight.WY], round * s[Flight.WZ]};
        double w = s[Flight.QW];
        double x = s[Flight.QX];
        double y = s[Flight.QY];
        double z = s[Flight.QZ];
        return new double[] {
                (1 - 2 * (y * y + z * z)) * body[0] + 2 * (x * y - w * z) * body[1] + 2 * (x * z + w * y) * body[2],
                2 * (x * y + w * z) * body[0] + (1 - 2 * (x * x + z * z)) * body[1] + 2 * (y * z - w * x) * body[2],
                2 * (x * z - w * y) * body[0] + 2 * (y * z + w * x) * body[1] + (1 - 2 * (x * x + y * y)) * body[2]};
    }

    /** Fins push the top, engines push the tail, so the same turn needs opposite signs. */
    @Test
    void finsAndEnginesTurnItTheRightWay() {
        for (int axis = 0; axis < 2; axis++) {
            var fins = still(5000);
            fins[Flight.VZ] = -500;
            var day = noAir();
            day[Flight.AIR] = 1;
            var ask = new float[Flight.ASK];
            ask[Flight.ASK_FIN_X + axis] = 1;
            for (int i = 0; i < 25; i++) {
                Flight.step(fins, day, ask);
            }
            assertTrue(nose(fins, axis) > 1e-4, "the fins push the top to this side");
            var engines = still(90_000);
            engines[Flight.FUEL] = 50_000;
            ask = new float[Flight.ASK];
            ask[Flight.ASK_THRUST] = 13;
            ask[Flight.ASK_GIMBAL_X + axis] = 1;
            for (int i = 0; i < 50; i++) {
                Flight.step(engines, day, ask);
            }
            assertTrue(nose(engines, axis) < -1e-4, "the engines push the tail to this side");
        }
    }

    private static float nose(float[] s, int axis) {
        return axis == 0 ? 2 * (s[Flight.QX] * s[Flight.QZ] + s[Flight.QW] * s[Flight.QY]) : 2 * (s[Flight.QY] * s[Flight.QZ] - s[Flight.QW] * s[Flight.QX]);
    }

    @Test
    void theSparesTakeOverForLostEngines() {
        var day = noAir();
        assertEquals(13, day[Flight.LIVE_13]);
        assertEquals(0, day[Flight.LIVE_13_X], 1e-6);
        assertEquals(0, day[Flight.LIVE_5_X], 1e-6);
        var works = new boolean[13];
        java.util.Arrays.fill(works, true);
        works[0] = false;
        Weather.engines(day, works);
        assertEquals(12, day[Flight.LIVE_13]);
        assertEquals(3, day[Flight.LIVE_3]);
        assertTrue(Math.abs(day[Flight.LIVE_3_X]) > 0.3, "but no longer in the middle");
    }

    @Test
    void thePilotByHandCatches() {
        int caught = 0;
        for (int i = 0; i < 200; i++) {
            caught += Tuning.fly(Pilot.NUMBERS, 800_000 + i, Weather.Season.NORMAL)[Flight.END] == Flight.CAUGHT ? 1 : 0;
        }
        assertTrue(caught >= 190, caught + " of 200");
    }

    @Test
    void theSameFlightTwiceIsTheSame() {
        var a = Tuning.fly(Pilot.NUMBERS, 5, Weather.Season.HARD);
        var b = Tuning.fly(Pilot.NUMBERS, 5, Weather.Season.HARD);
        org.junit.jupiter.api.Assertions.assertArrayEquals(a, b);
    }
}
