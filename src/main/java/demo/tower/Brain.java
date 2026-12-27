package demo.tower;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** The neural pilot: 42 numbers go in, two layers of 32 neurons, 6 wishes come out. It decides ten times a second. */
final class Brain {

    static final int INPUTS = 42;
    static final int NEURONS = 32;
    static final int FIRST = NEURONS * (INPUTS + 1);
    static final int SECOND = NEURONS * (NEURONS + 1);
    static final int WEIGHTS = FIRST + SECOND + Flight.ASK * (NEURONS + 1);

    private Brain() {
    }

    /** The weights that Practice found, from the resources. */
    static FloatArray load(String name) {
        try (var in = Brain.class.getResourceAsStream(name)) {
            var numbers = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
            var brain = new FloatArray(WEIGHTS);
            for (int i = 0; i < WEIGHTS; i++) {
                brain.set(i, numbers.get(i));
            }
            return brain;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // tag::see[]
    /** What it sees: only what the computer on board can know. The wind is not among it. */
    static void see(float[] s, float[] day, float[] in) {
        float middle = Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
        float w = s[Flight.QW];
        float x = s[Flight.QX];
        float y = s[Flight.QY];
        float q = s[Flight.QZ];
        float nx = 2 * (x * q + w * y);
        float ny = 2 * (y * q - w * x);
        float nz = 1 - 2 * (x * x + y * y);
        float up = Flight.FINS - middle;
        float px = s[Flight.X] + up * nx;
        float py = s[Flight.Y] + up * ny;
        float height = s[Flight.Z] + up * nz - Flight.ARMS;
        float down = -s[Flight.VZ];
        if (height < 300) { // remembers which way the wind pushes it
            float aim = TornadoMath.min(TornadoMath.max((height - 15) * 0.035f, 0), 40);
            s[Flight.MEMORY_X] = clamp(s[Flight.MEMORY_X] + 0.074f * (aim - px) * Flight.THINK * Flight.STEP, 0.4f);
            s[Flight.MEMORY_Y] = clamp(s[Flight.MEMORY_Y] - 0.074f * py * Flight.THINK * Flight.STEP, 0.4f);
        }
        in[0] = TornadoMath.tanh(height * 0.02f);
        in[1] = TornadoMath.tanh(height * 0.004f);
        in[2] = TornadoMath.tanh(height * 0.0006f);
        in[3] = height * 4e-5f;
        in[4] = TornadoMath.tanh(px * 0.15f);
        in[5] = TornadoMath.tanh(px * 0.02f);
        in[6] = TornadoMath.tanh(px * 0.002f);
        in[7] = TornadoMath.tanh(py * 0.15f);
        in[8] = TornadoMath.tanh(py * 0.02f);
        in[9] = TornadoMath.tanh(py * 0.002f);
        in[10] = TornadoMath.tanh(s[Flight.VX] * 0.3f);
        in[11] = TornadoMath.tanh(s[Flight.VX] * 0.025f);
        in[12] = TornadoMath.tanh(s[Flight.VY] * 0.3f);
        in[13] = TornadoMath.tanh(s[Flight.VY] * 0.025f);
        in[14] = TornadoMath.tanh(down * 0.15f);
        in[15] = TornadoMath.tanh(down * 0.02f);
        in[16] = down * 1e-3f;
        in[17] = nx * 4;
        in[18] = ny * 4;
        in[19] = s[Flight.WX] * 10;
        in[20] = s[Flight.WY] * 10;
        in[21] = s[Flight.WZ] * 5;
        in[22] = 4 * (x * y + w * q);
        in[23] = s[Flight.THRUST] / 13;
        in[24] = s[Flight.RING] == 0 ? 1 : 0;
        in[25] = s[Flight.RING] == 3 ? 1 : 0;
        in[26] = s[Flight.GIMBAL_X];
        in[27] = s[Flight.GIMBAL_Y];
        in[28] = s[Flight.FIN_X];
        in[29] = s[Flight.FIN_Y];
        in[30] = s[Flight.FUEL] * 1.25e-5f;
        in[31] = Flight.density(s[Flight.Z]) * down * down * 5e-6f;
        in[32] = TornadoMath.tanh((down * down * 0.5f / TornadoMath.max(height, 10)) * 0.02f); // how hard it has to brake from here
        in[33] = day[Flight.LIVE_13] - 12;
        boolean many = s[Flight.RING] == 0 || s[Flight.RING] == 13;
        in[34] = 2 * (many ? day[Flight.LIVE_13_X] : day[Flight.LIVE_3_X]);
        in[35] = 2 * (many ? day[Flight.LIVE_13_Y] : day[Flight.LIVE_3_Y]);
        in[36] = 3 * s[Flight.MEMORY_X];
        in[37] = 3 * s[Flight.MEMORY_Y];
        // where it comes down if nobody does anything; it falls ever steeper
        float left = TornadoMath.max(height, 0) / TornadoMath.max(down, 50);
        float bent = TornadoMath.max(1 - 4.9f * left / TornadoMath.max(down, 50), 0.3f);
        in[38] = TornadoMath.tanh((px + s[Flight.VX] * left * bent) * 0.003f);
        in[39] = TornadoMath.tanh((py + s[Flight.VY] * left * bent) * 0.003f);
        // how far the hull leans against its way
        in[40] = 5 * (nx + s[Flight.VX] / TornadoMath.max(down, 50));
        in[41] = 5 * (ny + s[Flight.VY] / TornadoMath.max(down, 50));
    }
    // end::see[]

    // tag::think[]
    /** @param noise a brain that is a little different: spread times the numbers from this place on are added to the weights.
     * @param neurons NEURONS; a constant would make the compiler of the GPU write out every loop, which takes it 40 seconds */
    static void think(FloatArray brain, FloatArray noise, int neurons, int from, float spread, float[] in, float[] one, float[] two, float[] ask) {
        int inputs = INPUTS - NEURONS + neurons;
        for (int n = 0; n < neurons; n++) {
            int at = n * (INPUTS + 1);
            float sum = brain.get(at + INPUTS) + spread * noise.get(from + at + INPUTS);
            for (int k = 0; k < inputs; k++) {
                sum += (brain.get(at + k) + spread * noise.get(from + at + k)) * in[k];
            }
            one[n] = TornadoMath.tanh(sum);
        }
        for (int n = 0; n < neurons; n++) {
            int at = FIRST + n * (NEURONS + 1);
            float sum = brain.get(at + NEURONS) + spread * noise.get(from + at + NEURONS);
            for (int k = 0; k < neurons; k++) {
                sum += (brain.get(at + k) + spread * noise.get(from + at + k)) * one[k];
            }
            two[n] = TornadoMath.tanh(sum);
        }
        for (int n = 0; n < Flight.ASK; n++) {
            int at = FIRST + SECOND + n * (NEURONS + 1);
            float sum = brain.get(at + NEURONS) + spread * noise.get(from + at + NEURONS);
            for (int k = 0; k < neurons; k++) {
                sum += (brain.get(at + k) + spread * noise.get(from + at + k)) * two[k];
            }
            float value = TornadoMath.tanh(sum);
            ask[n] = n == 0 ? 3.25f * (value + 1) * (value + 1) : value; // the thrust: 0 to 13 engines, finer where it is low
        }
    }
    // end::think[]

    private static float clamp(float value, float most) {
        return TornadoMath.min(TornadoMath.max(value, -most), most);
    }
}
