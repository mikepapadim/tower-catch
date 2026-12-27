package demo.tower;

import uk.ac.manchester.tornado.api.math.TornadoMath;

/**
 * The Ship's last seven kilometres: it falls on its belly and steers with four flaps, then three engines turn it upright, and the arms catch it. The
 * state, the day and what a pilot asks for are kept in the same places as in {@link Flight}. The body's x axis is the belly with the tiles. The first
 * of the wishes is counted in engines of the booster, so 13 means all three.
 */
final class Dive {

    static final float LENGTH = 52.1f;
    static final float DRY_MASS = 120_000; // without load, guess
    static final float DRY_MIDDLE = 22; // m above the engines, guess
    static final float FUEL_MIDDLE = 30; // the small tanks for the landing lie high up, guess
    static final float FUEL = 22_000; // for the landing, guess: enough for a burn as long as the 18 s of Flight 16, and some seconds more
    static final float PINS = 39; // m above the engines, where the arms hold it, guess
    static final float BELLY = 575; // m2 times the drag coefficient of hull and flaps, guess: it falls with about 65 m/s, as in the videos
    static final float SIDE = 380;
    static final float SHIFT = 2.4f; // m that the flaps can move the push of the air along the hull, guess
    static final float ASIDE = 1.3f; // m, to the side
    static final float TWIST = 330; // m3, guess
    private static final float SPIN_NORTH = 6.554e-5f;
    private static final float SPIN_UP = 3.197e-5f;

    // the numbers of the pilot by hand
    static final int LIGHT = 0; // s of falling that the turn costs
    static final int BRAKE = 1;
    static final int FLIP_POWER = 2; // engines, while it turns
    static final int AIM_X = 3; // m, where it wants to be when the engines light
    static final int FALL_HOLD = 4;
    static final int FALL_CALM = 5;
    static final int FALL_LEAN = 6;
    static final int SOFT = 7;
    static final int SOFT_FROM = 8;
    static final int TOUCH = 9;
    static final int HASTE = 10;
    static final int HOLD = 11;
    static final int CALM = 12;
    static final int LEAN = 13;
    static final int LEAN_END = 14;
    static final int TURN = 15;
    static final int TURN_CALM = 16;
    static final int FLIP_TURN = 17;
    static final int FALL_ROLL = 18;
    static final int SPARE = 19;
    static final int AHEAD = 20;
    static final int FLIP_LEAN = 21; // how far beyond upright it turns, against the speed that it got
    static final int THREE_UNTIL = 22; // m/s
    static final int TWO_UNTIL = 23;
    static final int COUNT = 24;
    static final float[] NUMBERS = {2.673f, 0.3110f, 1.245f, -147.7f, 0.06948f, 0.5510f, 0.2111f, 1.341f, 120.1f, 1.347f, 1.637f, 0.1983f, 1.058f, 0.5635f, 0.01879f, 2.338f, 4.229f, 2.937f, 0.6284f, 1.021f, 1.140f, 0.02168f, 30.26f, 9.256f};

    private Dive() {
    }

    static float middle(float dry, float fuel) {
        return (dry * DRY_MIDDLE + fuel * FUEL_MIDDLE) / (dry + fuel);
    }

    private static float still(float dry, float fuel, float middle) {
        return 2.5e7f * dry / DRY_MASS + fuel * (middle - FUEL_MIDDLE) * (middle - FUEL_MIDDLE) + 3e6f;
    }

    /** How the drag across the hull grows near the speed of sound. */
    private static float thick(float mach) {
        return 1 + 0.5f * TornadoMath.clamp((mach - 0.6f) * 2.5f, 0, 1);
    }

    // tag::dive[]
    /** One step of 1/50 s. */
    static void step(float[] s, float[] day, float[] ask) {
        engines(s, day, ask);
        float fuel = s[Flight.FUEL];
        float dry = day[Flight.DRY];
        float mass = dry + fuel;
        float middle = middle(dry, fuel);
        float z = s[Flight.Z];
        float w = s[Flight.QW];
        float x = s[Flight.QX];
        float y = s[Flight.QY];
        float q = s[Flight.QZ];
        float ax = 1 - 2 * (y * y + q * q);
        float ay = 2 * (x * y + w * q);
        float az = 2 * (x * q - w * y);
        float bx = 2 * (x * y - w * q);
        float by = 1 - 2 * (x * x + q * q);
        float bz = 2 * (y * q + w * x);
        float cx = 2 * (x * q + w * y);
        float cy = 2 * (y * q - w * x);
        float cz = 1 - 2 * (x * x + y * y);

        // the air that comes towards it, in the body's axes
        float rx = s[Flight.VX] - Flight.wind(z, s[Flight.TIME], day, 0);
        float ry = s[Flight.VY] - Flight.wind(z, s[Flight.TIME], day, 1);
        float rz = s[Flight.VZ];
        float ux = rx * ax + ry * ay + rz * az;
        float uy = rx * bx + ry * by + rz * bz;
        float uz = rx * cx + ry * cy + rz * cz;
        float speed = TornadoMath.sqrt(ux * ux + uy * uy + uz * uz);
        float half = 0.5f * Flight.density(z) * day[Flight.AIR];
        float thick = thick(speed / (20.0468f * TornadoMath.sqrt(Flight.temperature(z)))) * day[Flight.DRAG];

        // the belly catches the air; the flaps move the place where it pushes
        float push = s[Flight.THRUST] * (Flight.ENGINE_VACUUM - Flight.ENGINE_AIR * Flight.pressure(z)) * day[Flight.POWER];
        float fx = -half * speed * BELLY * thick * ux;
        float fy = -half * speed * SIDE * thick * uy;
        float along = -half * speed * Flight.FACE * 0.8f * uz * Flight.shield(push, half * speed * speed);
        float mx = 0;
        float my = SHIFT * s[Flight.FIN_X] * fx;
        float mz = -ASIDE * s[Flight.FIN_Y] * fx;
        mx += half * speed * TornadoMath.abs(ux) * TWIST * s[Flight.ROLL];
        // turning is damped
        mx -= half * speed * 7e4f * s[Flight.WX];
        my -= half * speed * 1.1e5f * s[Flight.WY];
        mz -= half * speed * 1.2e4f * s[Flight.WZ];

        // the engines
        float gx = push * Flight.GIMBAL * s[Flight.GIMBAL_X];
        float gy = push * Flight.GIMBAL * s[Flight.GIMBAL_Y];
        int ring = s[Flight.RING] > 2 ? Flight.LIVE_13 : s[Flight.RING] > 1 ? Flight.LIVE_5 : Flight.LIVE_3;
        fx += gx;
        fy += gy;
        along += push;
        mx += middle * gy + day[ring + 2] * push;
        my -= middle * gx + day[ring + 1] * push;
        mz += s[Flight.RING] > 1 ? push * 0.1f * s[Flight.ROLL] : 0; // one engine alone cannot; small jets help
        mz += 3e5f * s[Flight.ROLL];

        // move
        float dx = (fx * ax + fy * bx + along * cx) / mass - 2 * (SPIN_NORTH * s[Flight.VZ] - SPIN_UP * s[Flight.VY]);
        float dy = (fx * ay + fy * by + along * cy) / mass - 2 * SPIN_UP * s[Flight.VX];
        float dz = (fx * az + fy * bz + along * cz) / mass + 2 * SPIN_NORTH * s[Flight.VX] - Flight.gravity(z);
        float h = Flight.STEP;
        s[Flight.X] += (s[Flight.VX] + 0.5f * h * dx) * h;
        s[Flight.Y] += (s[Flight.VY] + 0.5f * h * dy) * h;
        s[Flight.Z] = z + (s[Flight.VZ] + 0.5f * h * dz) * h;
        s[Flight.VX] += dx * h;
        s[Flight.VY] += dy * h;
        s[Flight.VZ] += dz * h;

        // turn
        float still = still(dry, fuel, middle);
        float round = mass * Flight.RADIUS * Flight.RADIUS * 0.8f;
        float wx = s[Flight.WX];
        float wy = s[Flight.WY];
        float wz = s[Flight.WZ];
        wx += h * (mx - (round - still) * wy * wz) / still;
        wy += h * (my - (still - round) * wz * wx) / still;
        wz += h * mz / round;
        s[Flight.WX] = wx;
        s[Flight.WY] = wy;
        s[Flight.WZ] = wz;
        h = 0.5f * h;
        float nw = w - h * (x * wx + y * wy + q * wz);
        float nx = x + h * (w * wx + y * wz - q * wy);
        float ny = y + h * (w * wy + q * wx - x * wz);
        float nz = q + h * (w * wz + x * wy - y * wx);
        float one = 1 / TornadoMath.sqrt(nw * nw + nx * nx + ny * ny + nz * nz);
        s[Flight.QW] = nw * one;
        s[Flight.QX] = nx * one;
        s[Flight.QY] = ny * one;
        s[Flight.QZ] = nz * one;
        s[Flight.TIME] += Flight.STEP;
    }
    // end::dive[]

    /** Three engines light, then two are enough, then one. They do not light again. */
    private static void engines(float[] s, float[] day, float[] ask) {
        float want = ask[Flight.ASK_THRUST] * 3 / 13;
        float ring = s[Flight.RING];
        float least = Flight.LEAST;
        if (ring == 0 && want > 3 * least) {
            ring = 3;
        }
        if (ring == 3 && want < 3 * least && s[Flight.THRUST] > 0.8f) {
            ring = 2;
        }
        if (ring == 2 && want < 2 * least) {
            ring = 1;
        }
        s[Flight.RING] = ring;
        float live = ring == 3 ? day[Flight.LIVE_13] : ring == 2 ? day[Flight.LIVE_5] : ring == 1 ? day[Flight.LIVE_3] : 0;
        float target = TornadoMath.min(TornadoMath.max(want, least * live), live);
        if (s[Flight.FUEL] <= 0) {
            target = 0;
        }
        s[Flight.THRUST] += (target - s[Flight.THRUST]) * (Flight.STEP / 0.25f);
        s[Flight.FUEL] = TornadoMath.max(s[Flight.FUEL] - s[Flight.THRUST] * Flight.ENGINE_FLOW * day[Flight.POWER] * Flight.STEP, 0);
        s[Flight.GIMBAL_X] += (Flight.limit(ask[Flight.ASK_GIMBAL_X]) - s[Flight.GIMBAL_X]) * (Flight.STEP / 0.12f);
        s[Flight.GIMBAL_Y] += (Flight.limit(ask[Flight.ASK_GIMBAL_Y]) - s[Flight.GIMBAL_Y]) * (Flight.STEP / 0.12f);
        s[Flight.FIN_X] += (Flight.limit(ask[Flight.ASK_FIN_X]) - s[Flight.FIN_X]) * (Flight.STEP / 0.3f);
        s[Flight.FIN_Y] += (Flight.limit(ask[Flight.ASK_FIN_Y]) - s[Flight.FIN_Y]) * (Flight.STEP / 0.3f);
        s[Flight.ROLL] += (Flight.limit(ask[Flight.ASK_ROLL]) - s[Flight.ROLL]) * (Flight.STEP / 0.3f);
    }

    /** Has it arrived? */
    static void judge(float[] s, float[] day) {
        float middle = middle(day[Flight.DRY], s[Flight.FUEL]);
        float nx = 2 * (s[Flight.QX] * s[Flight.QZ] + s[Flight.QW] * s[Flight.QY]);
        float ny = 2 * (s[Flight.QY] * s[Flight.QZ] - s[Flight.QW] * s[Flight.QX]);
        float nz = 1 - 2 * (s[Flight.QX] * s[Flight.QX] + s[Flight.QY] * s[Flight.QY]);
        float x = s[Flight.X];
        float y = s[Flight.Y];
        float z = s[Flight.Z];
        float up = PINS - middle;
        float top = LENGTH - middle;
        float foot = z - middle * nz;
        float nose = z + top * nz;
        boolean low = TornadoMath.min(foot, nose) < Flight.TOWER_TOP;
        if (s[Flight.END] != 0 || s[Flight.TIME] > 149) {
            s[Flight.END] = Flight.LOST;
        } else if (low && (Flight.inTower(x, y) || Flight.inTower(x - middle * nx, y - middle * ny) || Flight.inTower(x + top * nx, y + top * ny))) {
            s[Flight.END] = Flight.TOWER;
        } else if (z + up * nz <= Flight.ARMS) {
            s[Flight.END] = off(s, day) <= 1 ? Flight.CAUGHT : Flight.MISSED;
        }
    }

    /** How far it is from a catch: 1 or less is one. */
    static float off(float[] s, float[] day) {
        return Flight.off(s, PINS - middle(day[Flight.DRY], s[Flight.FUEL]));
    }

    private static float glide(float way, float hold) {
        return TornadoMath.clamp(way * hold, -22, 22);
    }

    /** Come down on the far side of the tower, and move in over the last metres. */
    private static float aim(float height) {
        return TornadoMath.min(TornadoMath.max((height - 12) * 0.1f, 0), 35);
    }

    /** Both pilots remember which way the wind takes it: while it glides, and again over the last 200 m. */
    private static void remember(float[] s, float px, float py, float height) {
        float time = Flight.THINK * Flight.STEP;
        if (s[Flight.RING] == 0) {
            s[Flight.MEMORY_X] = TornadoMath.clamp(s[Flight.MEMORY_X] + 0.05f * time * (glide(-130 - s[Flight.X], 0.08f) - s[Flight.VX]), -1.5f, 1.5f);
            s[Flight.MEMORY_Y] = TornadoMath.clamp(s[Flight.MEMORY_Y] + 0.05f * time * (glide(-s[Flight.Y], 0.08f) - s[Flight.VY]), -1.5f, 1.5f);
        } else if (height > 200) {
            s[Flight.MEMORY_X] = 0;
            s[Flight.MEMORY_Y] = 0;
        } else {
            s[Flight.MEMORY_X] = Flight.limit(s[Flight.MEMORY_X] + 0.03f * (aim(height) - px) * time);
            s[Flight.MEMORY_Y] = Flight.limit(s[Flight.MEMORY_Y] - 0.03f * py * time);
        }
    }

    // tag::hand[]
    /** The pilot by hand: glide to a place above the pad, light the engines, turn upright, and then come down like the booster. */
    static void classic(float[] s, float[] day, float[] n, float[] ask) {
        float fuel = s[Flight.FUEL];
        float mass = day[Flight.DRY] + fuel;
        float middle = middle(day[Flight.DRY], fuel);
        float z = s[Flight.Z];
        float w = s[Flight.QW];
        float x = s[Flight.QX];
        float y = s[Flight.QY];
        float q = s[Flight.QZ];
        float nx = 2 * (x * q + w * y);
        float ny = 2 * (y * q - w * x);
        float nz = 1 - 2 * (x * x + y * y);
        float up = PINS - middle;
        float px = s[Flight.X] + up * nx;
        float py = s[Flight.Y] + up * ny;
        float height = z + up * nz - Flight.ARMS;
        float down = -s[Flight.VZ];
        float half = 0.5f * Flight.density(z);
        float engine = Flight.ENGINE_VACUUM - Flight.ENGINE_AIR * Flight.pressure(z);
        remember(s, px, py, height);
        float brake = TornadoMath.min(n[BRAKE] * 3, 0.9f * day[Flight.LIVE_13]) * engine / mass - 9.8f; // two engines do it as well as three
        float bx; // where belly and nose should look to, nearly
        float by;
        float bz;
        float tx;
        float ty;
        float tz;
        float turn;
        if (s[Flight.RING] == 0) {
            float way = n[LIGHT] * down + 0.5f * down * down / brake + 20;
            ask[Flight.ASK_THRUST] = z - Flight.ARMS < way ? n[FLIP_POWER] * 13 / 3 : 0;
            // so fast it should glide, so hard it should push, and what the wind takes away
            float sx = n[FALL_CALM] * (glide(n[AIM_X] - s[Flight.X], n[FALL_HOLD]) - s[Flight.VX]) + s[Flight.MEMORY_X];
            float sy = n[FALL_CALM] * (glide(-s[Flight.Y], n[FALL_HOLD]) - s[Flight.VY]) + s[Flight.MEMORY_Y];
            // the air pushes against the belly, so the belly looks away from where it should go; to the side only the flaps push, not the round hull
            bx = -Flight.limit(sx * 0.11f / n[FALL_LEAN]) * n[FALL_LEAN];
            by = -Flight.limit(sy * 0.3f / n[FALL_ROLL]) * n[FALL_ROLL];
            bz = -1;
            tx = 1;
            ty = 0;
            tz = bx;
            turn = n[TURN] * 0.5f;
        } else {
            float soft = n[SOFT_FROM];
            float soon = n[AHEAD] * (s[Flight.THRUST] * engine * nz / mass - 9.8f);
            float later = down - soon;
            float there = height - n[AHEAD] * (down - 0.5f * soon);
            float allowed = TornadoMath.sqrt(n[TOUCH] * n[TOUCH] + 2 * n[SOFT] * TornadoMath.min(TornadoMath.max(there, 0), soft) + 2 * brake * TornadoMath.max(there - soft, 0));
            float slow = (height > soft ? brake : n[SOFT]) + (later - allowed) * n[HASTE];
            float want = TornadoMath.max(mass * (9.8f + slow), 0) / engine / TornadoMath.max(nz, 0.5f);
            if (nz < 0.8f) {
                want = n[FLIP_POWER];
            }
            if (s[Flight.RING] == 3 && down > n[THREE_UNTIL]) { // an engine that is off stays off
                want = TornadoMath.max(want, 3.05f * Flight.LEAST);
            } else if (s[Flight.RING] == 2 && down > n[TWO_UNTIL]) {
                want = TornadoMath.max(want, 2.05f * Flight.LEAST);
            }
            ask[Flight.ASK_THRUST] = want * 13 / 3;
            float aim = aim(height);
            float sx = n[HOLD] * (aim - px) - n[CALM] * s[Flight.VX];
            float sy = -n[HOLD] * py - n[CALM] * s[Flight.VY];
            sx += s[Flight.MEMORY_X];
            sy += s[Flight.MEMORY_Y];
            float most = TornadoMath.min(0.03f + n[LEAN_END] * TornadoMath.max(height, 0), n[LEAN]);
            float pull = TornadoMath.max(s[Flight.THRUST] * engine / mass, 6);
            tx = sx / pull - n[FLIP_LEAN] * s[Flight.VX] * (nz < 0.9f ? 1 : 0);
            ty = sy / pull;
            float big = TornadoMath.sqrt(tx * tx + ty * ty);
            float part = big > most ? most / big : 1;
            tx *= part;
            ty *= part;
            tz = 1;
            bx = 1;
            by = 0;
            bz = -tx;
            turn = nz < 0.8f ? n[FLIP_TURN] : n[TURN];
        }
        // the turn that brings both there, in the axes of the body
        float ax = 1 - 2 * (y * y + q * q);
        float ay = 2 * (x * y + w * q);
        float az = 2 * (x * q - w * y);
        float ex = 0.6f * (ny * tz - nz * ty) + 0.6f * (ay * bz - az * by);
        float ey = 0.6f * (nz * tx - nx * tz) + 0.6f * (az * bx - ax * bz);
        float ez = 0.6f * (nx * ty - ny * tx) + 0.6f * (ax * by - ay * bx);
        float rx = ex * ax + ey * ay + ez * az;
        float ry = ex * 2 * (x * y - w * q) + ey * (1 - 2 * (x * x + q * q)) + ez * 2 * (y * q + w * x);
        float rz = ex * nx + ey * ny + ez * nz;
        float still = still(day[Flight.DRY], fuel, middle);
        float calm = n[TURN_CALM];
        float mx = still * (turn * rx - calm * s[Flight.WX]);
        float my = still * (turn * ry - calm * s[Flight.WY]);
        float gimbal = s[Flight.THRUST] * engine * Flight.GIMBAL * middle + 1e4f;
        float dynamic = half * down * down;
        float belly = TornadoMath.max(-az, 0.02f); // how flat it lies
        float flaps = dynamic * BELLY * belly * belly;
        ask[Flight.ASK_FIN_X] = belly < 0.3f ? 0 : Flight.limit(-my / (SHIFT * flaps + 1e4f)); // the air pushes to minus x
        ask[Flight.ASK_FIN_Y] = Flight.limit(1.2f * (3 * rz - 4 * s[Flight.WZ]));
        float upright = TornadoMath.max(nz, 0);
        ask[Flight.ASK_ROLL] = upright > 0.5f ? Flight.limit(3 * rz - 5 * s[Flight.WZ]) : Flight.limit(mx / (dynamic * TWIST + 1e4f));
        ask[Flight.ASK_GIMBAL_X] = s[Flight.RING] == 0 ? 0 : Flight.limit(-my / gimbal);
        ask[Flight.ASK_GIMBAL_Y] = s[Flight.RING] == 0 ? 0 : Flight.limit(mx / gimbal);
    }
    // end::hand[]

    /** What the network sees, as many numbers as for the booster. */
    static void see(float[] s, float[] day, float[] in) {
        float middle = middle(day[Flight.DRY], s[Flight.FUEL]);
        float w = s[Flight.QW];
        float x = s[Flight.QX];
        float y = s[Flight.QY];
        float q = s[Flight.QZ];
        float nx = 2 * (x * q + w * y);
        float ny = 2 * (y * q - w * x);
        float nz = 1 - 2 * (x * x + y * y);
        float up = PINS - middle;
        float px = s[Flight.X] + up * nx;
        float py = s[Flight.Y] + up * ny;
        float height = s[Flight.Z] + up * nz - Flight.ARMS;
        float down = -s[Flight.VZ];
        remember(s, px, py, height);
        in[0] = TornadoMath.tanh(height * 0.02f);
        in[1] = TornadoMath.tanh(height * 0.004f);
        in[2] = TornadoMath.tanh(height * 0.0008f);
        in[3] = height * 1.5e-4f;
        in[4] = TornadoMath.tanh(px * 0.15f);
        in[5] = TornadoMath.tanh(px * 0.02f);
        in[6] = TornadoMath.tanh(px * 0.002f);
        in[7] = TornadoMath.tanh(py * 0.15f);
        in[8] = TornadoMath.tanh(py * 0.02f);
        in[9] = TornadoMath.tanh(py * 0.002f);
        in[10] = TornadoMath.tanh(s[Flight.VX] * 0.3f);
        in[11] = TornadoMath.tanh(s[Flight.VX] * 0.04f);
        in[12] = TornadoMath.tanh(s[Flight.VY] * 0.3f);
        in[13] = TornadoMath.tanh(s[Flight.VY] * 0.04f);
        in[14] = TornadoMath.tanh(down * 0.15f);
        in[15] = TornadoMath.tanh((down - 60) * 0.03f);
        in[16] = nz;
        in[17] = nz > 0.5f ? nx * 4 : 2;
        in[18] = ny * 4;
        in[19] = s[Flight.WX] * 5;
        in[20] = s[Flight.WY] * 3;
        in[21] = s[Flight.WZ] * 5;
        in[22] = 4 * (x * y + w * q);
        in[23] = s[Flight.THRUST] / 3;
        in[24] = s[Flight.RING] == 0 ? 1 : 0;
        in[25] = s[Flight.RING] == 1 ? 1 : 0;
        in[26] = s[Flight.GIMBAL_X];
        in[27] = s[Flight.GIMBAL_Y];
        in[28] = s[Flight.FIN_X];
        in[29] = s[Flight.FIN_Y];
        in[30] = s[Flight.FUEL] * 3e-5f;
        in[31] = nx;
        in[32] = TornadoMath.tanh((down * down * 0.5f / TornadoMath.max(height, 8)) * 0.05f);
        in[33] = day[Flight.LIVE_13] - 2;
        in[34] = day[Flight.LIVE_13_X] * 2;
        in[35] = day[Flight.LIVE_13_Y] * 2;
        in[36] = 2 * s[Flight.MEMORY_X];
        in[37] = 2 * s[Flight.MEMORY_Y];
        float left = TornadoMath.max(height, 0) / TornadoMath.max(down, 40);
        in[38] = TornadoMath.tanh((px + s[Flight.VX] * left) * 0.005f);
        in[39] = TornadoMath.tanh((py + s[Flight.VY] * left) * 0.005f);
        in[40] = 3 * 2 * (x * q - w * y) + 3; // the belly: how flat, and to which side
        in[41] = 4 * 2 * (x * y + w * q) * (nz < 0.5f ? 1 : 0) + 4 * 2 * (y * q + w * x) * (nz < 0.5f ? 1 : 0);
    }
}
