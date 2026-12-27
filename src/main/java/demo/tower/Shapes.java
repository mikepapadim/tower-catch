package demo.tower;

import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** The things in the picture, each as the distance to its surface: rays walk that far at once. Shapes are drawn after photographs, by eye. */
final class Shapes {

    // what a thing is, 24 numbers each
    static final int AT = 0; // its lowest point seen from the eye, m
    static final int AXES = 3; // its x, y and z axes in the world
    static final int KIND = 12; // 0 nothing, 1 the booster, 2 the Ship, 3 only a fire
    static final int FIRE = 13; // engines at full power
    static final int RINGS = 14; // m, how wide the burning engines stand
    static final int THIN = 15; // 0 at sea level, 1 in space: the jets get wide
    static final int HOT = 16; // the air glows around it
    static final int FLAPS = 17; // rad, two at the front and two at the back
    static final int THING = 24;
    static final int THINGS = 2;

    static final float SHIP = 52.1f; // m long
    static final float REACH = 14; // m, all of a thing is within this distance of its axis

    private Shapes() {
    }

    static float box(float x, float y, float z, float a, float b, float c) {
        float dx = TornadoMath.abs(x) - a;
        float dy = TornadoMath.abs(y) - b;
        float dz = TornadoMath.abs(z) - c;
        float ox = TornadoMath.max(dx, 0);
        float oy = TornadoMath.max(dy, 0);
        float oz = TornadoMath.max(dz, 0);
        return TornadoMath.sqrt(ox * ox + oy * oy + oz * oz) + TornadoMath.min(TornadoMath.max(dx, TornadoMath.max(dy, dz)), 0);
    }

    private static float tube(float r, float z, float radius, float low, float high) {
        float a = r - radius;
        float b = TornadoMath.max(low - z, z - high);
        float oa = TornadoMath.max(a, 0);
        float ob = TornadoMath.max(b, 0);
        return TornadoMath.sqrt(oa * oa + ob * ob) + TornadoMath.min(TornadoMath.max(a, b), 0);
    }

    /** A ring of nozzles. */
    private static float bells(float x, float y, float z, float ring, float count, float wide, float deep) {
        float sector = 6.2831853f / count;
        float angle = TornadoMath.atan2(y, x);
        angle -= sector * TornadoMath.floor(angle / sector + 0.5f);
        float r = TornadoMath.sqrt(x * x + y * y);
        float px = r * TornadoMath.cos(angle) - ring;
        float py = r * TornadoMath.sin(angle);
        float own = TornadoMath.sqrt(px * px + py * py);
        float radius = wide * (0.45f + 0.55f * TornadoMath.sqrt(TornadoMath.clamp(-z / deep, 0, 1)));
        return tube(own, z, radius, -deep, 0.5f) * 0.8f;
    }

    // tag::booster[]
    /** The booster, standing on z = 0. */
    static float booster(float x, float y, float z, FloatArray things, int at) {
        float r = TornadoMath.sqrt(x * x + y * y);
        float d = tube(r, z, Flight.RADIUS, 0, Flight.LENGTH);
        if (z < 3) {
            for (int i = 0; i < 3; i++) {
                d = TornadoMath.min(d, bells(x, y, z, i == 0 ? 3.75f : i == 1 ? 2.4f : 0.9f, i == 0 ? 20 : i == 1 ? 10 : 3, 0.6f, i == 0 ? 1.5f : 1.7f));
            }
        }
        if (z < 26) { // the long covers near the engines
            float ax = TornadoMath.abs(x) * 0.7071f + TornadoMath.abs(y) * 0.7071f;
            float ay = TornadoMath.abs(TornadoMath.abs(x) - TornadoMath.abs(y)) * 0.7071f;
            d = TornadoMath.min(d, box(ax - 4.5f, ay, z - 11, 0.55f, 0.7f, 11) - 0.15f);
        }
        if (z > Flight.FINS - 6 && z < Flight.FINS + 6) {
            float h = z - Flight.FINS;
            for (int i = 0; i < 3; i++) {
                d = TornadoMath.min(d, fin(i == 0 ? x : i == 1 ? y : -y, i == 0 ? y : i == 1 ? -x : x, h, things.get(at + FLAPS + i)));
            }
        }
        return d;
    }
    // end::booster[]

    /** One grid of steel, that sticks out along x. */
    private static float fin(float x, float y, float z, float angle) {
        float c = TornadoMath.cos(angle);
        float s = TornadoMath.sin(angle);
        float v = c * y - s * z;
        float w = s * y + c * z;
        float plate = box(x - 7.6f, v, w, 2.7f, 2.4f, 0.55f);
        float root = box(x - 4.7f, v, w, 0.8f, 0.9f, 0.7f);
        if (plate > 1) {
            return TornadoMath.min(plate, root);
        }
        float gx = (x + v) * 1.05f;
        float gy = (x - v) * 1.05f;
        gx = TornadoMath.abs(gx - TornadoMath.floor(gx) - 0.5f);
        gy = TornadoMath.abs(gy - TornadoMath.floor(gy) - 0.5f);
        float bars = (0.42f - TornadoMath.max(gx, gy)) * 0.65f; // inside a hole it is positive
        float frame = TornadoMath.max(TornadoMath.abs(x - 7.6f) - 2.45f, TornadoMath.abs(v) - 2.15f);
        float hole = TornadoMath.min(bars, -frame);
        return TornadoMath.min(TornadoMath.max(plate, hole), root);
    }

    /** The Ship, standing on z = 0, its tiles towards +x. */
    static float ship(float x, float y, float z, FloatArray things, int at) {
        float r = TornadoMath.sqrt(x * x + y * y);
        float d;
        if (z < 36) {
            d = tube(r, z, Flight.RADIUS, 0, 40);
        } else {
            float part = TornadoMath.clamp((z - 36) / 16.1f, 0, 1);
            float wide = Flight.RADIUS * TornadoMath.pow(TornadoMath.max(1 - part * part, 0), 0.62f);
            d = TornadoMath.max((r - wide) * 0.75f, z - SHIP);
        }
        if (z < 3) {
            for (int i = 0; i < 2; i++) {
                d = TornadoMath.min(d, bells(i == 0 ? x : -x, y, z, i == 0 ? 1.1f : 3, 3, i == 0 ? 0.6f : 1.15f, i == 0 ? 1.2f : 2));
            }
        }
        if (z < 16 || z > 32) {
            boolean back = z < 16;
            for (int i = 0; i < 2; i++) {
                float side = i == 0 ? y : -y;
                d = TornadoMath.min(d, flap(back ? x : x + 0.8f, side - (back ? 4.2f : 3.2f), z - (back ? 8 : 42), things.get(at + FLAPS + (back ? 2 : 0) + i), back ? 4.2f : 3.4f, back ? 6 : 3.8f));
            }
        }
        return d;
    }

    /** Folds back, away from the tiles. */
    private static float flap(float x, float y, float z, float angle, float wide, float high) {
        float c = TornadoMath.cos(angle);
        float s = TornadoMath.sin(angle);
        float u = c * x + s * y;
        float v = -s * x + c * y;
        float cut = TornadoMath.max(z * 0.35f + v * 0.6f - wide * 0.85f, 0); // its corner is cut off
        return (box(u, v - wide * 0.5f, z, 0.28f, wide * 0.5f + 0.4f, high) + cut * 0.35f) * 0.85f;
    }

    static float thing(float x, float y, float z, FloatArray things, int at) {
        return things.get(at + KIND) == 1 ? booster(x, y, z, things, at) : ship(x, y, z, things, at);
    }

    // tag::tower[]
    /** The tower with its arms, the mount below, and tanks. @param open rad, how far the arms are open, @param high where they hold */
    static float tower(float x, float y, float z, float open, float high) {
        float tx = x - Flight.TOWER_X;
        float ax = TornadoMath.abs(tx);
        float ay = TornadoMath.abs(y);
        float ground = TornadoMath.max(z - Flight.TOWER_TOP, -z);
        float d = TornadoMath.max(TornadoMath.max(TornadoMath.abs(ax - 5.3f), TornadoMath.abs(ay - 5.3f)) - 0.65f, ground);
        float cell = 9;
        float zc = z - cell * TornadoMath.floor(z / cell) - cell / 2; // one storey
        float side = TornadoMath.min(TornadoMath.abs(ax - 5.3f), TornadoMath.abs(ay - 5.3f));
        float inside = TornadoMath.max(ax, ay) - 5.6f;
        float bar = TornadoMath.max(side, cell / 2 - TornadoMath.abs(zc)) - 0.35f;
        float across = TornadoMath.abs(ax - 5.3f) < TornadoMath.abs(ay - 5.3f) ? ay : ax;
        float cross = TornadoMath.max(side, TornadoMath.abs(TornadoMath.abs(zc) * 1.17f - across) * 0.65f) - 0.28f;
        d = TornadoMath.min(d, TornadoMath.max(TornadoMath.max(TornadoMath.min(bar, cross), inside), ground));
        d = TornadoMath.min(d, box(tx, y, z - Flight.TOWER_TOP, 6.2f, 6.2f, 0.6f));
        d = TornadoMath.min(d, box(tx - 2, y, z - Flight.TOWER_TOP - 5, 0.3f, 0.3f, 5));
        d = TornadoMath.min(d, box(tx + 1.5f, y, z - 60, 1.6f, 1.6f, 60)); // the lift inside

        // the arms, on a carriage
        float az = z - high;
        d = TornadoMath.min(d, box(tx - 6.4f, y, az + 2, 1.1f, 6.8f, 4));
        float hx = tx - 7;
        float hy = ay - 5.4f;
        float c = TornadoMath.cos(open);
        float s = TornadoMath.sin(open);
        float u = c * hx + s * hy;
        float v = -s * hx + c * hy;
        float arm = box(u - 10, v - 0.9f, az + 1.5f, 10.5f, 0.75f, 1.5f);
        if (arm < 1) { // a frame of bars, not a block
            float uc = u - 3 * TornadoMath.floor(u / 3) - 1.5f;
            float hollow = TornadoMath.max(TornadoMath.abs(TornadoMath.abs(uc) * 0.9f - TornadoMath.abs(az + 1.5f)) - 0.25f, TornadoMath.abs(v - 0.9f) - 0.6f);
            float edge = TornadoMath.min(1.5f - TornadoMath.abs(az + 1.5f), 10.5f - TornadoMath.abs(u - 10)) - 0.35f;
            arm = TornadoMath.max(arm, TornadoMath.min(edge, hollow));
        }
        d = TornadoMath.min(d, arm);

        // the mount: a table with a hole
        float r = TornadoMath.sqrt(x * x + y * y);
        float table = TornadoMath.max(box(x, y, z - 17, 9, 9, 1.8f), 5.2f - r);
        d = TornadoMath.min(d, table);
        d = TornadoMath.min(d, box(TornadoMath.abs(x) - 7.6f, ay - 7.6f, z - 8, 1.2f, 1.2f, 8));
        return d;
    }

    /** Tanks behind the tower, two rows. */
    static float tanks(float x, float y, float z) {
        float row = TornadoMath.abs(x + 118) - 9;
        float place = TornadoMath.clamp(TornadoMath.floor(y / 14 + 0.5f), -4, 3) * 14;
        float dy = y - place;
        float r = TornadoMath.sqrt(row * row + dy * dy);
        float dome = TornadoMath.sqrt(r * r + TornadoMath.max(z - 25, 0) * TornadoMath.max(z - 25, 0) * 2.5f);
        return TornadoMath.max(dome - 5.4f, -z) * 0.7f;
    }
    // end::tower[]
}
