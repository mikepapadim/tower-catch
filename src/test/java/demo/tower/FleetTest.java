package demo.tower;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.SplittableRandom;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("gpu")
class FleetTest {

    /** 512 whole flights in hard weather, step by step the same as in plain Java. */
    @Test
    void theGpuFliesLikeJava() {
        try (var fleet = new Fleet(512)) {
            for (int i = 0; i < 512; i++) {
                var dice = new SplittableRandom(700_000 + i);
                var day = Weather.day(dice, Weather.Season.HARD);
                fleet.put(i, Weather.arrival(dice), day);
            }
            fleet.fly();
            for (int i = 0; i < 512; i++) {
                float[] java = Tuning.fly(Pilot.NUMBERS, 700_000 + i, Weather.Season.HARD);
                float[] gpu = fleet.end(i);
                assertEquals(java[Flight.END], gpu[Flight.END], "flight " + i);
                assertEquals(java[Flight.X], gpu[Flight.X], 0.1);
                assertEquals(java[Flight.Y], gpu[Flight.Y], 0.1);
                assertEquals(java[Flight.TIME], gpu[Flight.TIME], 0.03);
            }
        }
    }
}
