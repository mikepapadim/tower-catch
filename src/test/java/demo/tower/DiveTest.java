package demo.tower;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The way of the Ship: orbit, back into the air, belly first, catch. */
class DiveTest {

    /** Without air and engines height and speed change, but the energy does not. Seen from the turning Earth, the turning takes its part. */
    @Test
    void theOrbitKeepsItsEnergy() {
        var start = Mission.SHIP.getLast();
        var way = Ascent.coast(start, Ascent.period(start) / 2);
        double first = energy(start);
        for (int i = 0; i < way.size(); i += 100) {
            assertEquals(first, energy(way.get(i)), Math.abs(first) * 1e-6);
        }
    }

    @Test
    void theEntryEndsAboveTheTower() {
        var end = Ascent.entry(Ascent.HOME, 0, Ascent.DIVE).getLast();
        assertEquals(-500, end.p()[0], 5);
        assertEquals(0, end.p()[1], 5);
        assertEquals(93, end.speed(), 3); // where weight and drag are equal
    }

    /** At the end of the fall the air carries the whole weight. */
    @Test
    void theBellyFallsAsFastAsTheFormulaSays() {
        var day = calm();
        float[] s = Weather.dive();
        for (int i = 0; i < 6000 && s[Flight.Z] > 2000; i++) {
            Craft.step(s, day, new float[Flight.ASK]);
        }
        double weight = (Dive.DRY_MASS + s[Flight.FUEL]) * 9.8;
        double formula = Math.sqrt(2 * weight / (Flight.density(s[Flight.Z]) * Dive.BELLY));
        assertEquals(formula, -s[Flight.VZ], 0.06 * formula);
    }

    @Test
    void thePilotByHandCatches() {
        int caught = 0;
        for (int i = 0; i < 64; i++) {
            caught += Tuning.fly(Dive.NUMBERS, 900_000 + i, Weather.Season.NORMAL, true)[Flight.END] == Flight.CAUGHT ? 1 : 0;
        }
        assertTrue(caught >= 58, caught + " of 64");
    }

    @Test
    @Tag("gpu")
    void theGpuFliesLikeJava() {
        try (var fleet = new Fleet(512, true)) {
            for (int i = 0; i < 512; i++) {
                var dice = new SplittableRandom(700_000 + i);
                var day = Weather.day(dice, Weather.Season.HARD, true);
                fleet.put(i, Weather.arrival(dice, true), day);
            }
            fleet.fly();
            int same = 0;
            for (int i = 0; i < 512; i++) {
                float[] java = Tuning.fly(Dive.NUMBERS, 700_000 + i, Weather.Season.HARD, true);
                float[] gpu = fleet.end(i);
                same += java[Flight.END] == gpu[Flight.END] && Math.abs(java[Flight.X] - gpu[Flight.X]) < 0.1 && Math.abs(java[Flight.Y] - gpu[Flight.Y]) < 0.1 ? 1 : 0;
            }
            assertEquals(512, same);
        }
    }

    private static float[] calm() {
        return Weather.day(new SplittableRandom(1), new Weather.Season(0, 0, 0, 0), true);
    }

    private static double energy(Ascent.Moment m) {
        double[] r = {m.p()[0], m.p()[1], m.p()[2] + Ascent.EARTH};
        double turn = Ascent.length(Ascent.cross(Ascent.AXIS, r));
        return m.speed() * m.speed() / 2 - 3.986004418e14 / Ascent.length(r) - turn * turn / 2;
    }
}
