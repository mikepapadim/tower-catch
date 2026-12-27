package demo.tower;

import uk.ac.manchester.tornado.api.math.TornadoMath;

/**
 * Sunlight in the air: blue from the air itself, white from haze, and the ozone that keeps the evening blue. One scattering is followed along the ray;
 * the light that is scattered more often is a guess. Numbers after Hillaire (2020) and Bruneton (2008); the Sun's way through the air after Schueler.
 */
final class Air {

    static final float EARTH = 6_374_000;
    static final float TOP = 90_000;
    static final float SUN = 20; // the light of the Sun above the air, in the units of the picture
    private static final float THIN = 8000; // m, in which the air gets thinner by e
    private static final float HAZE = 1200;

    private Air() {
    }

    /** How much air lies between a point and space, along a direction, against that straight up from the ground. @param up the cosine to upright */
    static float through(float height, float up, float scale) {
        float x = (EARTH + height) / scale;
        float c = TornadoMath.sqrt(1.5707963f * x);
        float dense = TornadoMath.exp(-height / scale);
        if (up >= 0) {
            return dense * c / ((c - 1) * up + 1);
        }
        float low = TornadoMath.sqrt(TornadoMath.max(1 - up * up, 0)) * x;
        float rest = TornadoMath.min(x - low, 60);
        return dense * TornadoMath.min(2 * TornadoMath.sqrt(1.5707963f * low) * TornadoMath.exp(rest) - c / ((c - 1) * -up + 1), 1e6f);
    }

    /** The part of sunlight that arrives. @param channel 0 red, 1 green, 2 blue */
    static float arrives(float height, float up, int channel) {
        float air = through(height, up, THIN) * THIN;
        float haze = through(height, up, HAZE) * HAZE;
        return TornadoMath.exp(-air * thin(channel) - haze * 6e-6f - 15_000 * ozone(channel) * layer(height, up));
    }

    /** The ozone is a layer 25 km up: how often, and how slanted, does the light cross it? */
    private static float layer(float height, float up) {
        float high = 25_000;
        float near = (EARTH + height) / (EARTH + high);
        float inside = 1 - near * near * (1 - up * up);
        if (height > high && (up > 0 || inside < 0)) {
            return 0;
        }
        float once = 1 / TornadoMath.sqrt(TornadoMath.max(inside, 1e-4f));
        return height > high ? 2 * once : once;
    }

    static float thin(int channel) {
        return channel == 0 ? 5.802e-6f : channel == 1 ? 13.558e-6f : 33.1e-6f;
    }

    private static float ozone(int channel) {
        return channel == 0 ? 0.65e-6f : channel == 1 ? 1.881e-6f : 0.085e-6f;
    }

    // tag::look[]
    /**
     * Along a ray: what the air adds, and how much it lets through.
     *
     * @param x from here, in the axes of the tower
     * @param far where the ray ends, m
     * @param sx to the Sun
     * @param out red, green, blue of the air, then the parts of red, green, blue that pass
     */
    static void look(float x, float y, float z, float dx, float dy, float dz, float far, float sx, float sy, float sz, int steps, float shake, float[] out) {
        out[0] = 0;
        out[1] = 0;
        out[2] = 0;
        // into the shell of air, and out of it
        float b = x * dx + y * dy + z * dz + EARTH * dz;
        float c = x * x + y * y + z * z + 2 * EARTH * z - 2 * EARTH * TOP - TOP * TOP;
        float root = b * b - c;
        float air = 0;
        float haze = 0;
        float near = 0;
        if (root > 0) {
            root = TornadoMath.sqrt(root);
            near = TornadoMath.max(-b - root, 0);
            far = TornadoMath.min(far, -b + root);
        } else {
            far = 0;
        }
        if (far > near) {
            float cos = dx * sx + dy * sy + dz * sz;
            float phase = 0.0596831f * (1 + cos * cos);
            float g = 0.78f;
            float under = 1 + g * g - 2 * g * cos;
            float glare = 0.1193662f * (1 - g * g) * (1 + cos * cos) / ((2 + g * g) * under * TornadoMath.sqrt(under));
            float before = 0;
            for (int i = 0; i < steps; i++) {
                float part = (i + 1f) / steps;
                float end = z > TOP ? part : part * part; // most steps near the eye, but from space there is nothing near the eye
                float wide = (end - before) * (far - near);
                float t = near + (before + (end - before) * shake) * (far - near);
                before = end;
                float px = x + dx * t;
                float py = y + dy * t;
                float pz = z + dz * t;
                float height = TornadoMath.max(pz + (px * px + py * py) / (2 * EARTH), 0);
                float a = TornadoMath.exp(-height / THIN) * wide;
                float h = TornadoMath.exp(-height / HAZE) * wide;
                float up = (px * sx + py * sy + (pz + EARTH) * sz) / (EARTH + height);
                float soft = TornadoMath.clamp(up * 3 + 0.65f, 0, 1);
                for (int k = 0; k < 3; k++) {
                    float pass = TornadoMath.exp(-(air + 0.5f * a) * thin(k) - (haze + 0.5f * h) * 6e-6f);
                    float light = arrives(height, up, k);
                    float again = 0.028f * arrives(height + 9000, up + 0.06f, k) * soft; // what was scattered more than once
                    out[k] += SUN * pass * (a * thin(k) * (phase * light + again) + h * 5e-6f * (glare * light + again));
                }
                air += a;
                haze += h;
            }
        }
        for (int k = 0; k < 3; k++) {
            out[3 + k] = TornadoMath.exp(-air * thin(k) - haze * 6e-6f);
        }
    }
    // end::look[]
}
