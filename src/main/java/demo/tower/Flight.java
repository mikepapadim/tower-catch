package demo.tower;

import uk.ac.manchester.tornado.api.math.TornadoMath;

/**
 * The flight of one stage near the tower, in steps of 1/50 of a second: forces, turning, engines, fins, wind. The GPU flies thousands at once with
 * these methods, and the page flies one with them on the CPU.
 *
 * <p>x points away from the tower, y along the coast, z up, in metres. The tower's arms close around x = y = 0. The body's z axis points to its nose.
 */
final class Flight {

    static final float STEP = 0.02f;
    static final int THINK = 5; // steps between two decisions of a pilot

    // the state
    static final int X = 0; // of the centre of mass
    static final int Y = 1;
    static final int Z = 2;
    static final int VX = 3;
    static final int VY = 4;
    static final int VZ = 5;
    static final int QW = 6; // turns the body's axes into the world's
    static final int QX = 7;
    static final int QY = 8;
    static final int QZ = 9;
    static final int WX = 10; // turning, around the body's axes
    static final int WY = 11;
    static final int WZ = 12;
    static final int FUEL = 13; // kg, both propellants
    static final int THRUST = 14; // in engines at full power
    static final int GIMBAL_X = 15; // where the engines push the tail, -1 to 1
    static final int GIMBAL_Y = 16;
    static final int FIN_X = 17; // where the fins push the top, -1 to 1
    static final int FIN_Y = 18;
    static final int ROLL = 19;
    static final int RING = 20; // engines that were asked to burn: 0, 13, 5 or 3
    static final int TIME = 21;
    static final int END = 22; // 0 while it flies
    static final int MEMORY_X = 23; // of the pilot: the push of the wind, as it seems so far, m/s2
    static final int MEMORY_Y = 24;
    static final int STATE = 25;

    // how it ended
    static final int CAUGHT = 1;
    static final int MISSED = 2;
    static final int TOWER = 3;
    static final int GROUND = 4;
    static final int LOST = 5; // turned over, broke in the air, or took too long

    // what the pilot asks for
    static final int ASK_THRUST = 0; // in engines at full power
    static final int ASK_GIMBAL_X = 1;
    static final int ASK_GIMBAL_Y = 2;
    static final int ASK_FIN_X = 3;
    static final int ASK_FIN_Y = 4;
    static final int ASK_ROLL = 5;
    static final int ASK = 6;

    // what differs between flights: the stage, its engines and the weather
    static final int DRY = 0; // kg
    static final int LIVE_13 = 1; // how many of these engines work, and where the middle of their push is
    static final int LIVE_13_X = 2;
    static final int LIVE_13_Y = 3;
    static final int LIVE_5 = 4;
    static final int LIVE_5_X = 5;
    static final int LIVE_5_Y = 6;
    static final int LIVE_3 = 7;
    static final int LIVE_3_X = 8;
    static final int LIVE_3_Y = 9;
    static final int WIND_X = 10; // at 10 m
    static final int WIND_Y = 11;
    static final int JET_X = 12; // at 11 km
    static final int JET_Y = 13;
    static final int GUSTS = 14; // m/s
    static final int PHASE = 15; // six of them
    static final int PUSH_X = 21; // a gust by hand, m/s
    static final int PUSH_Y = 22;
    static final int PUSH_AT = 23; // when it is strongest
    static final int AIR = 24; // density against the standard, 1 is normal; 0 switches the air off
    static final int DRAG = 25; // against the estimate
    static final int POWER = 26; // of the engines against the book
    static final int KIND = 27; // 0 the booster, 1 the Ship
    static final int DAY = 28;

    // the booster. SpaceX publishes the length, the diameter, the engines; what is marked with "guess" is an estimate, see docs/numbers.md
    static final float LENGTH = 72.3f;
    static final float RADIUS = 4.5f;
    static final float FACE = 63.6f; // m2
    static final float DRY_MASS = 290_000; // guess
    static final float DRY_MIDDLE = 28; // m above the engines, guess
    static final float FUEL_MIDDLE = 9; // guess
    static final float FINS = 61; // m above the engines; the points that rest on the arms are here too
    static final float FIN_AREA = 20; // m2 each, three of them, guess
    static final float FIN_LIFT = 2.0f; // per radian, guess
    static final float FIN_ANGLE = 0.4f; // at most, guess
    static final float GIMBAL = 0.26f; // at most, 15 degrees
    static final float ENGINE_VACUUM = 2_601_000; // N: 2452 kN at sea level with 330 s, and 350 s in vacuum
    static final float ENGINE_AIR = 149_000; // N lost at sea level
    static final float ENGINE_FLOW = 757.7f; // kg/s
    static final float LEAST = 0.4f; // the lowest throttle, guess

    static final float ARMS = 100; // m above the ground, where the arms hold it
    static final float TOWER_X = -17; // the middle of the tower
    static final float TOWER_HALF = 6;
    static final float TOWER_TOP = 146;

    // what the arms can still hold, guess
    static final float CATCH_X = 3;
    static final float CATCH_Y = 2;
    static final float CATCH_SIDE = 1.5f; // m/s
    static final float CATCH_DOWN = 3; // m/s
    static final float CATCH_TILT = 0.07f; // 4 degrees
    static final float CATCH_ROLL = 0.17f; // 10 degrees

    static final float BREAKS = 60_000; // Pa of air from the side, more than the hull can take, guess

    private static final float SPIN_NORTH = 6.554e-5f; // the turning Earth at 26 degrees north
    private static final float SPIN_UP = 3.197e-5f;

    private Flight() {
    }

    /** Pressure against sea level, by the standard atmosphere of 1976. */
    static float pressure(float z) {
        if (z < 11_000) {
            return TornadoMath.pow(1 - 2.25577e-5f * z, 5.25588f);
        }
        if (z < 20_000) {
            return 0.223361f * TornadoMath.exp((11_000 - z) / 6341.62f);
        }
        if (z < 32_000) {
            return 0.054033f * TornadoMath.pow(1 + (z - 20_000) / 216_650, -34.1632f);
        }
        return 0.0085666f * TornadoMath.pow(1 + (z - 32_000) * 2.8f / 228_650, -12.2011f);
    }

    /** Kelvin. */
    static float temperature(float z) {
        if (z < 11_000) {
            return 288.15f - 0.0065f * z;
        }
        if (z < 20_000) {
            return 216.65f;
        }
        if (z < 32_000) {
            return 216.65f + 0.001f * (z - 20_000);
        }
        return TornadoMath.min(228.65f + 0.0028f * (z - 32_000), 270.65f);
    }

    /** kg/m3 */
    static float density(float z) {
        return 1.225f * pressure(z) * 288.15f / temperature(z);
    }

    /**
     * Drag of a blunt cylinder with three open fins that falls with its engines first. The shape of the curve is known; its height is a guess, chosen
     * so that the speeds are close to those on the screen of the real flights: about 1,200 m/s at 30 km and 350 m/s at 1 km.
     */
    static float drag(float mach) {
        if (mach < 0.7f) {
            return 1.2f;
        }
        if (mach < 1.2f) {
            return 1.2f + (mach - 0.7f) * 1.6f;
        }
        if (mach < 4) {
            return 2 - (mach - 1.2f) * 0.15f;
        }
        return 1.58f;
    }

    /** The jets push the air away, so that it drags less: 1 with the engines off. */
    static float shield(float push, float dynamic) {
        return dynamic * FACE / (dynamic * FACE + push + 1);
    }

    /** @param axis 0 for x, 1 for y */
    static float wind(float z, float time, float[] day, int axis) {
        float low = day[WIND_X + axis] * TornadoMath.pow(TornadoMath.max(z, 2) * 0.1f, 0.15f);
        float jet = day[JET_X + axis];
        float steady;
        if (z < 1000) {
            steady = low;
        } else if (z < 11_000) {
            float part = (z - 1000) * 1e-4f;
            steady = day[WIND_X + axis] * 1.9953f * (1 - part) + jet * part;
        } else {
            steady = jet * TornadoMath.max(1 - (z - 11_000) / 14_000, 0);
        }
        int phase = PHASE + 3 * axis;
        float gust = 0.6f * TornadoMath.sin(0.45f * time + day[phase]) + 0.5f * TornadoMath.sin(1.1f * time + 0.004f * z + day[phase + 1])
                + 0.35f * TornadoMath.sin(2.7f * time + 0.011f * z + day[phase + 2]);
        float since = (time - day[PUSH_AT]) / 1.2f;
        float hand = day[PUSH_X + axis] * TornadoMath.exp(-since * since);
        return steady + day[GUSTS] * gust + hand;
    }

    /** m above the engines */
    static float middle(float dry, float fuel) {
        return (dry * DRY_MIDDLE + fuel * FUEL_MIDDLE) / (dry + fuel);
    }

    // tag::step[]
    /** One step of 1/50 s. */
    static void step(float[] s, float[] day, float[] ask) {
        engines(s, day, ask);
        float fuel = s[FUEL];
        float mass = day[DRY] + fuel;
        float middle = middle(day[DRY], fuel);
        float z = s[Z];

        // the body's axes in the world
        float w = s[QW];
        float x = s[QX];
        float y = s[QY];
        float q = s[QZ];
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
        float rx = s[VX] - wind(z, s[TIME], day, 0);
        float ry = s[VY] - wind(z, s[TIME], day, 1);
        float rz = s[VZ];
        float ux = rx * ax + ry * ay + rz * az;
        float uy = rx * bx + ry * by + rz * bz;
        float uz = rx * cx + ry * cy + rz * cz;
        float speed = TornadoMath.sqrt(ux * ux + uy * uy + uz * uz);
        float across = TornadoMath.sqrt(ux * ux + uy * uy);
        float half = 0.5f * density(z) * day[AIR];
        float mach = speed / (20.0468f * TornadoMath.sqrt(temperature(z)));

        // the hull: drag along it, a push at the end that goes first, and the air that flows across
        float push = s[THRUST] * (ENGINE_VACUUM - ENGINE_AIR * pressure(z)) * day[POWER];
        float along = -half * speed * uz * FACE * drag(mach) * day[DRAG] * shield(push, half * speed * speed);
        float first = half * TornadoMath.abs(uz) * FACE * 2;
        float side = half * across * LENGTH * 2 * RADIUS * 0.8f;
        float fx = -(first + side) * ux;
        float fy = -(first + side) * uy;
        float end = uz < 0 ? 4 : LENGTH - 6;
        float turn = first * (end - middle) + side * (0.5f * LENGTH - middle);
        float mx = turn * uy; // the push at height h above the middle turns by h x force
        float my = -turn * ux;

        // turning is damped by the air too
        float damp = half * speed * LENGTH * 2 * RADIUS * 330;
        mx -= damp * s[WX];
        my -= damp * s[WY];
        float mz = -half * speed * FIN_AREA * 3 * RADIUS * RADIUS * FIN_LIFT * s[WZ];

        // three fins: one on the far side from the tower, two above the points that rest on the arms
        float grip = half * uz * uz * FIN_AREA * FIN_LIFT;
        float slip = half * TornadoMath.abs(uz) * FIN_AREA * FIN_LIFT;
        float one = grip * FIN_ANGLE * limit(s[FIN_Y] + 0.4f * s[ROLL]) - slip * uy;
        float left = grip * FIN_ANGLE * limit(-s[FIN_X] - 0.5f * s[FIN_Y] + 0.8f * s[ROLL]) + slip * ux;
        float right = grip * FIN_ANGLE * limit(s[FIN_X] - 0.5f * s[FIN_Y] + 0.8f * s[ROLL]) - slip * ux;
        float finX = right - left;
        fx += finX;
        fy += one;
        mx -= (FINS - middle) * one;
        my += (FINS - middle) * finX;
        mz += RADIUS * (one + left + right);

        // the engines
        float gx = push * GIMBAL * s[GIMBAL_X];
        float gy = push * GIMBAL * s[GIMBAL_Y];
        int ring = s[RING] > 12 ? LIVE_13 : s[RING] > 4 ? LIVE_5 : LIVE_3;
        fx += gx;
        fy += gy;
        along += push;
        mx += middle * gy + day[ring + 2] * push;
        my -= middle * gx + day[ring + 1] * push;
        mz += push * 0.12f * s[ROLL]; // they lean around the middle

        // move
        float dx = (fx * ax + fy * bx + along * cx) / mass - 2 * (SPIN_NORTH * s[VZ] - SPIN_UP * s[VY]);
        float dy = (fx * ay + fy * by + along * cy) / mass - 2 * SPIN_UP * s[VX];
        float dz = (fx * az + fy * bz + along * cz) / mass + 2 * SPIN_NORTH * s[VX] - gravity(z);
        s[X] += (s[VX] + 0.5f * STEP * dx) * STEP;
        s[Y] += (s[VY] + 0.5f * STEP * dy) * STEP;
        s[Z] = z + (s[VZ] + 0.5f * STEP * dz) * STEP;
        s[VX] += dx * STEP;
        s[VY] += dy * STEP;
        s[VZ] += dz * STEP;

        // turn
        float away = middle - FUEL_MIDDLE;
        float still = 1.25e8f * day[DRY] / DRY_MASS + fuel * away * away;
        float round = mass * RADIUS * RADIUS * 0.9f;
        float wx = s[WX];
        float wy = s[WY];
        float wz = s[WZ];
        wx += STEP * (mx - (round - still) * wy * wz) / still;
        wy += STEP * (my - (still - round) * wz * wx) / still;
        wz += STEP * mz / round;
        s[WX] = wx;
        s[WY] = wy;
        s[WZ] = wz;
        float h = 0.5f * STEP;
        float nw = w - h * (x * wx + y * wy + q * wz);
        float nx = x + h * (w * wx + y * wz - q * wy);
        float ny = y + h * (w * wy + q * wx - x * wz);
        float nz = q + h * (w * wz + x * wy - y * wx);
        float one1 = 1 / TornadoMath.sqrt(nw * nw + nx * nx + ny * ny + nz * nz);
        s[QW] = nw * one1;
        s[QX] = nx * one1;
        s[QY] = ny * one1;
        s[QZ] = nz * one1;
        s[TIME] += STEP;
        if (half * speed * across > BREAKS) {
            s[END] = LOST;
        }
    }
    // end::step[]

    static float gravity(float z) {
        return 9.7898f * (1 - 3.14e-7f * z); // at 26 degrees north, with the turning Earth
    }

    static float limit(float value) {
        return TornadoMath.min(TornadoMath.max(value, -1), 1);
    }

    /** The engine computer, the same for every pilot: 13 engines light, and the outer ones go out when fewer are enough. They do not light again. */
    static void engines(float[] s, float[] day, float[] ask) {
        float want = ask[ASK_THRUST];
        float ring = s[RING];
        if (ring == 0 && want > 13 * LEAST) {
            ring = 13;
        }
        if (ring == 13 && want < 13 * LEAST && s[THRUST] > 13 * LEAST * 0.7f) {
            ring = 5;
        }
        if (ring == 5 && want < 5 * LEAST) {
            ring = 3;
        }
        s[RING] = ring;
        float live = ring == 13 ? day[LIVE_13] : ring == 5 ? day[LIVE_5] : ring == 3 ? day[LIVE_3] : 0;
        float target = TornadoMath.min(TornadoMath.max(want, LEAST * live), live);
        if (s[FUEL] <= 0) {
            target = 0;
        }
        s[THRUST] += (target - s[THRUST]) * (STEP / 0.25f);
        s[FUEL] = TornadoMath.max(s[FUEL] - s[THRUST] * ENGINE_FLOW * day[POWER] * STEP, 0);
        s[GIMBAL_X] += (limit(ask[ASK_GIMBAL_X]) - s[GIMBAL_X]) * (STEP / 0.12f);
        s[GIMBAL_Y] += (limit(ask[ASK_GIMBAL_Y]) - s[GIMBAL_Y]) * (STEP / 0.12f);
        s[FIN_X] += (limit(ask[ASK_FIN_X]) - s[FIN_X]) * (STEP / 0.2f);
        s[FIN_Y] += (limit(ask[ASK_FIN_Y]) - s[FIN_Y]) * (STEP / 0.2f);
        s[ROLL] += (limit(ask[ASK_ROLL]) - s[ROLL]) * (STEP / 0.2f);
    }

    /** Has it arrived? Sets END. Where the catch points are and how fast they go is what counts, not the middle. */
    static void judge(float[] s, float[] day) {
        float up = FINS - middle(day[DRY], s[FUEL]);
        float nx = 2 * (s[QX] * s[QZ] + s[QW] * s[QY]); // the nose
        float ny = 2 * (s[QY] * s[QZ] - s[QW] * s[QX]);
        float nz = 1 - 2 * (s[QX] * s[QX] + s[QY] * s[QY]);
        float px = s[X] + up * nx;
        float pz = s[Z] + up * nz;
        float low = s[X] - (FINS - up) * nx;
        float foot = s[Z] - (FINS - up) * nz;
        if (s[END] != 0 || nz < 0.5f || s[TIME] > 150) {
            s[END] = LOST;
        } else if (foot < TOWER_TOP && (inTower(px, s[Y] + up * ny) || inTower(s[X], s[Y]) || inTower(low, s[Y] - (FINS - up) * ny))) {
            s[END] = TOWER;
        } else if (pz <= ARMS) {
            s[END] = good(s, day) ? CAUGHT : MISSED;
        } else if (foot < 0) {
            s[END] = GROUND;
        }
    }

    static boolean inTower(float x, float y) {
        return x < TOWER_X + TOWER_HALF + RADIUS && x > TOWER_X - TOWER_HALF - RADIUS && y < TOWER_HALF + RADIUS && y > -TOWER_HALF - RADIUS;
    }

    /** Would the arms hold it here? */
    static boolean good(float[] s, float[] day) {
        return off(s, day) <= 1;
    }

    /** How far it is from a catch: 1 or less is one. The worst of the six counts. */
    static float off(float[] s, float[] day) {
        return off(s, FINS - middle(day[DRY], s[FUEL]));
    }

    /** @param up from the centre of mass to the points that rest on the arms */
    static float off(float[] s, float up) {
        float w = s[QW];
        float x = s[QX];
        float y = s[QY];
        float q = s[QZ];
        float nx = 2 * (x * q + w * y);
        float ny = 2 * (y * q - w * x);
        // the turning moves the catch points sideways
        float sx = s[VX] + up * (s[WY] * (1 - 2 * (y * y + q * q)) - s[WX] * 2 * (x * y - w * q));
        float sy = s[VY] + up * (s[WY] * 2 * (x * y + w * q) - s[WX] * (1 - 2 * (x * x + q * q)));
        float roll = 2 * (x * y + w * q);
        float worst = TornadoMath.abs(s[X] + up * nx) / CATCH_X;
        worst = TornadoMath.max(worst, TornadoMath.abs(s[Y] + up * ny) / CATCH_Y);
        worst = TornadoMath.max(worst, TornadoMath.sqrt(sx * sx + sy * sy) / CATCH_SIDE);
        worst = TornadoMath.max(worst, TornadoMath.abs(s[VZ]) / CATCH_DOWN);
        worst = TornadoMath.max(worst, TornadoMath.sqrt(nx * nx + ny * ny) / CATCH_TILT);
        float straight = 1 - 2 * (y * y + q * q);
        return straight < 0 ? TornadoMath.max(worst, 10) : TornadoMath.max(worst, TornadoMath.abs(roll) / CATCH_ROLL);
    }
}
