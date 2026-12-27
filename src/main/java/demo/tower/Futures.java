package demo.tower;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.SplittableRandom;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** What can still happen: the GPU flies the rest of the flight 4,096 times, each in slightly other wind, and counts the catches. */
final class Futures implements AutoCloseable {

    static final int FLIGHTS = 4096;
    static final int SHOWN = 72;
    static final int POINTS = 40;

    private final Fleet fleet;
    private final SplittableRandom dice = new SplittableRandom(20);
    double chance = Double.NaN;
    double millis;

    Futures(FloatArray brain, boolean ship) {
        fleet = new Fleet(FLIGHTS, ship);
        for (int i = 0; i < Brain.WEIGHTS; i++) {
            fleet.brain.set(i, brain.get(i));
        }
    }

    /** Flies nothing for one step, so that the kernel is ready. */
    void warm() {
        fleet.shape.set(Fleet.STEPS, 1);
        fleet.start.init(0);
        fleet.days.init(1);
        fleet.fly();
        fleet.shape.set(Fleet.STEPS, 7500);
    }

    // tag::futures[]
    /** @param hand whether the pilot by hand flies, @return the trails for the page */
    byte[] look(float[] state, float[] day, boolean hand) {
        var other = new float[Flight.DAY];
        for (int i = 0; i < FLIGHTS; i++) {
            System.arraycopy(day, 0, other, 0, Flight.DAY);
            if (i > 0) { // nobody knows how the wind goes on, nor the air and the engines to the last percent
                for (int k = 0; k < 6; k++) {
                    other[Flight.PHASE + k] = (float) (dice.nextDouble() * 2 * Math.PI);
                }
                other[Flight.WIND_X] += 1.5f * (float) dice.nextGaussian();
                other[Flight.WIND_Y] += 1.5f * (float) dice.nextGaussian();
                other[Flight.GUSTS] *= 0.6f + 0.8f * dice.nextFloat();
                other[Flight.DRAG] *= 1 + 0.05f * (float) dice.nextGaussian();
                other[Flight.POWER] *= 1 + 0.01f * (float) dice.nextGaussian();
            }
            fleet.put(i, state, other);
        }
        int most = Math.max((int) (1.15 * (Craft.ship(day) ? state[Flight.Z] / 68 + 12 : seconds(state)) / Flight.STEP), 200);
        int every = Math.max(most / POINTS, 1);
        fleet.shape.set(Fleet.BRAIN, hand ? 0 : 1);
        fleet.shape.set(Fleet.TRAIL, every);
        long start = System.nanoTime();
        fleet.fly();
        millis = (System.nanoTime() - start) / 1e6;
        fleet.trails();
        int caught = 0;
        for (int i = 0; i < FLIGHTS; i++) {
            caught += fleet.end.get(Flight.END * FLIGHTS + i) == Flight.CAUGHT ? 1 : 0;
        }
        chance = (double) caught / FLIGHTS;
        return trails(every);
    }
    // end::futures[]

    private static double seconds(float[] s) {
        return s[Flight.Z] / Math.max(-s[Flight.VZ] * 0.55, 12) + 6;
    }

    private byte[] trails(int every) {
        var bytes = ByteBuffer.allocate(12 + SHOWN * (4 + 12 * POINTS)).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(2).putInt(SHOWN).putInt(POINTS);
        for (int j = 0; j < SHOWN; j++) {
            int i = j * (FLIGHTS / SHOWN);
            bytes.putFloat(fleet.end.get(Flight.END * FLIGHTS + i));
            int steps = Math.round((fleet.end.get(Flight.TIME * FLIGHTS + i) - fleet.start.get(Flight.TIME * FLIGHTS + i)) / Flight.STEP);
            for (int p = 0; p < POINTS; p++) {
                boolean flies = p * every < steps && p < Fleet.POINTS;
                for (int k = 0; k < 3; k++) {
                    bytes.putFloat(flies ? fleet.trail.get(3 * p * FLIGHTS + k * FLIGHTS + i) : fleet.end.get(k * FLIGHTS + i));
                }
            }
        }
        return bytes.array();
    }

    @Override
    public void close() {
        fleet.close();
    }
}
