package demo.tower;

import uk.ac.manchester.tornado.api.math.TornadoMath;

/**
 * Two pilots for the booster. One is written by hand, in the way that such controllers are usually built. The other is a neural network. Both see the
 * same and ask for the same: neither knows the wind.
 */
final class Pilot {

    // the numbers of the pilot by hand; a search over many flights chose them, see Tuning
    static final int BRAKE = 0; // part of the full power that it plans with
    static final int SOFT = 1; // m/s2, how the last metres slow down
    static final int SOFT_FROM = 2; // m above the arms
    static final int AHEAD = 3; // s, for the engines to follow
    static final int HASTE_HIGH = 4;
    static final int HASTE_LOW = 5;
    static final int SLOPE = 6; // how it moves in from the far side
    static final int FALL_TO = 7; // m above the arms: here it should be on the way already
    static final int FALL_LEAN = 8;
    static final int HOLD_13 = 9;
    static final int CALM_13 = 10;
    static final int HOLD_3 = 11;
    static final int CALM_3 = 12;
    static final int LEARN = 13; // the push of the wind
    static final int LEAN = 14;
    static final int LEAN_END = 15;
    static final int TURN = 16;
    static final int TURN_CALM = 17;
    static final int ALL_UNTIL = 18; // m/s, 13 engines burn at least so long
    static final int AIR_HELPS = 19;
    static final int FALL_HOLD = 20;
    static final int FALL_CALM = 21;
    static final int TOUCH = 22; // m/s
    static final int HULL = 23; // how much of what the hull can take it uses
    static final int COUNT = 24;
    static final float[] NUMBERS = {0.8847f, 1.328f, 503.4f, 0.7382f, 2.265f, 1.940f, 0.03490f, 648.9f, 0.4761f, 0.2491f, 1.070f, 0.2043f,
            0.7828f, 0.07382f, 0.6280f, 0.01444f, 2.376f, 4.454f, 109.8f, 1.591f, 9.641f, 10.12f, 0.7635f, 1.075f};

    private Pilot() {
    }

    /** How fast it may fall at this height above the arms, so that the brakes still do. */
    static float allowed(float height, float brake, float[] n) {
        float low = TornadoMath.min(TornadoMath.max(height, 0), n[SOFT_FROM]);
        float high = TornadoMath.max(height - n[SOFT_FROM], 0);
        return TornadoMath.sqrt(n[TOUCH] * n[TOUCH] + 2 * n[SOFT] * low + 2 * brake * high);
    }

    // tag::classic[]
    /** The one by hand: where should it be, so how should it speed up, so how should it lean, so what do fins and engines do. */
    static void classic(float[] s, float[] day, float[] n, float[] ask) {
        float mass = day[Flight.DRY] + s[Flight.FUEL];
        float middle = Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
        float z = s[Flight.Z];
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
        float height = z + up * nz - Flight.ARMS;
        float down = -s[Flight.VZ];
        float speed = TornadoMath.sqrt(s[Flight.VX] * s[Flight.VX] + s[Flight.VY] * s[Flight.VY] + down * down);
        float half = 0.5f * Flight.density(z);
        float dynamic = half * speed * speed;
        float drag = Flight.drag(speed / (20.0468f * TornadoMath.sqrt(Flight.temperature(z))));
        float engine = Flight.ENGINE_VACUUM - Flight.ENGINE_AIR * Flight.pressure(z);
        drag *= Flight.shield(s[Flight.THRUST] * engine, dynamic);

        // down: brake late and hard with 13 engines, then slowly with three
        float brake = n[BRAKE] * day[Flight.LIVE_13] * engine / mass - 9.8f;
        if (s[Flight.RING] == 0) {
            // the way it needs to stop, with the air helping
            float air = n[AIR_HELPS] * half * Flight.FACE * drag / mass; // the jets will push most of it away
            float soft = allowed(n[SOFT_FROM], brake, n);
            float way = 0.5f / air * TornadoMath.log((brake + air * down * down) / (brake + air * soft * soft));
            ask[Flight.ASK_THRUST] = height - n[SOFT_FROM] - 0.45f * down < way ? 13 : 0;
        } else {
            // the engines need time to follow, so look a moment ahead
            float soon = n[AHEAD] * ((s[Flight.THRUST] * engine + dynamic * Flight.FACE * drag) / mass - 9.8f);
            float later = down - soon;
            float there = allowed(height - n[AHEAD] * (down - 0.5f * soon), brake, n);
            float slow = (height > n[SOFT_FROM] ? brake : n[SOFT]) + (later - there) * (height > n[SOFT_FROM] ? n[HASTE_HIGH] : n[HASTE_LOW]);
            ask[Flight.ASK_THRUST] = TornadoMath.max(mass * (9.8f + slow) - dynamic * Flight.FACE * drag, 0) / engine;
            if (s[Flight.RING] == 13 && down > n[ALL_UNTIL]) {
                ask[Flight.ASK_THRUST] = TornadoMath.max(ask[Flight.ASK_THRUST], 13 * Flight.LEAST);
            }
        }

        // sideways: come from the far side of the tower, and move in over the last metres
        float aim = TornadoMath.min(TornadoMath.max((height - 15) * n[SLOPE], 0), 40);
        float sx;
        float sy;
        float most;
        if (s[Flight.RING] == 0) {
            float left = TornadoMath.max((height - n[FALL_TO]) / TornadoMath.max(down, 50), 4);
            float bent = TornadoMath.max(1 - 4.9f * left / TornadoMath.max(down, 50), 0.3f); // it falls ever steeper, so it does not come as far
            sx = n[FALL_HOLD] * (aim - px - s[Flight.VX] * left * bent) / (left * left) + (n[FALL_HOLD] - n[FALL_CALM]) * s[Flight.VX] / left;
            sy = n[FALL_HOLD] * (-py - s[Flight.VY] * left * bent) / (left * left) + (n[FALL_HOLD] - n[FALL_CALM]) * s[Flight.VY] / left;
            most = TornadoMath.min(n[FALL_LEAN], n[HULL] * Flight.BREAKS / (dynamic + 1)); // the hull must hold
        } else {
            float hold = s[Flight.THRUST] > 6 ? n[HOLD_13] : n[HOLD_3];
            float calm = s[Flight.THRUST] > 6 ? n[CALM_13] : n[CALM_3];
            sx = hold * (aim - px) - calm * s[Flight.VX];
            sy = -hold * py - calm * s[Flight.VY];
            if (height < 300) {
                s[Flight.MEMORY_X] = clamp(s[Flight.MEMORY_X] + n[LEARN] * (aim - px) * Flight.THINK * Flight.STEP, 0.4f);
                s[Flight.MEMORY_Y] = clamp(s[Flight.MEMORY_Y] - n[LEARN] * py * Flight.THINK * Flight.STEP, 0.4f);
            }
            sx += s[Flight.MEMORY_X];
            sy += s[Flight.MEMORY_Y];
            most = TornadoMath.min(0.03f + n[LEAN_END] * TornadoMath.max(height, 0), n[LEAN]);
        }

        lean(s, day, n, ask, sx, sy, most);
    }
    // end::classic[]

    /** Leans it so that it speeds up sideways by sx and sy, in m/s2, if that takes no more than the largest lean. */
    private static void lean(float[] s, float[] day, float[] n, float[] ask, float sx, float sy, float most) {
        float mass = day[Flight.DRY] + s[Flight.FUEL];
        float w = s[Flight.QW];
        float x = s[Flight.QX];
        float y = s[Flight.QY];
        float q = s[Flight.QZ];
        float nx = 2 * (x * q + w * y);
        float ny = 2 * (y * q - w * x);
        float speed = TornadoMath.sqrt(s[Flight.VX] * s[Flight.VX] + s[Flight.VY] * s[Flight.VY] + s[Flight.VZ] * s[Flight.VZ]);
        float dynamic = 0.5f * Flight.density(s[Flight.Z]) * speed * speed;
        float engine = Flight.ENGINE_VACUUM - Flight.ENGINE_AIR * Flight.pressure(s[Flight.Z]);
        float drag = Flight.drag(speed / (20.0468f * TornadoMath.sqrt(Flight.temperature(s[Flight.Z])))) * Flight.shield(s[Flight.THRUST] * engine, dynamic);
        // leaning: the thrust pulls to where the nose points, the air pushes to the other side, and only as far as the hull does not follow its way
        float calmX = -s[Flight.VX] / speed;
        float calmY = -s[Flight.VY] / speed;
        float leanX = nx - calmX;
        float leanY = ny - calmY;
        float hull = dynamic * (Flight.FACE * (2 - drag) + 520 * TornadoMath.sqrt(leanX * leanX + leanY * leanY) + 2 * Flight.FIN_AREA * Flight.FIN_LIFT);
        float gain = s[Flight.THRUST] * engine - hull;
        float tx = calmX;
        float ty = calmY;
        if (TornadoMath.abs(gain) > 1_000_000) {
            boolean burns = s[Flight.THRUST] > 0.5f;
            float wx = burns ? (mass * sx - hull * calmX) / gain : mass * sx / gain;
            float wy = burns ? (mass * sy - hull * calmY) / gain : mass * sy / gain;
            float big = TornadoMath.sqrt(wx * wx + wy * wy);
            float part = big > most ? most / big : 1;
            tx = burns ? part * wx : calmX + part * wx;
            ty = burns ? part * wy : calmY + part * wy;
        }

        turn(s, day, n, ask, tx, ty);
    }

    // tag::turn[]
    /** Turns the nose to where its x and y are tx and ty. */
    static void turn(float[] s, float[] day, float[] n, float[] ask, float tx, float ty) {
        float middle = Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
        float z = s[Flight.Z];
        float w = s[Flight.QW];
        float x = s[Flight.QX];
        float y = s[Flight.QY];
        float q = s[Flight.QZ];
        float nx = 2 * (x * q + w * y);
        float ny = 2 * (y * q - w * x);
        float nz = 1 - 2 * (x * x + y * y);
        float up = Flight.FINS - middle;
        float down = -s[Flight.VZ];
        float half = 0.5f * Flight.density(z);
        float engine = Flight.ENGINE_VACUUM - Flight.ENGINE_AIR * Flight.pressure(z);
        float ex = ny - nz * ty;
        float ey = nz * tx - nx;
        float ez = nx * ty - ny * tx;
        float bx = ex * (1 - 2 * (y * y + q * q)) + ey * 2 * (x * y + w * q) + ez * 2 * (x * q - w * y);
        float by = ex * 2 * (x * y - w * q) + ey * (1 - 2 * (x * x + q * q)) + ez * 2 * (y * q + w * x);
        float away = middle - Flight.FUEL_MIDDLE;
        float still = 1.25e8f * day[Flight.DRY] / Flight.DRY_MASS + s[Flight.FUEL] * away * away;
        float ux = s[Flight.VX] * (1 - 2 * (y * y + q * q)) + s[Flight.VY] * 2 * (x * y + w * q) - down * 2 * (x * q - w * y);
        float uy = s[Flight.VX] * 2 * (x * y - w * q) + s[Flight.VY] * (1 - 2 * (x * x + q * q)) - down * 2 * (y * q + w * x);
        float grip = half * down * down * Flight.FIN_AREA * Flight.FIN_LIFT;
        float first = half * down * Flight.FACE * 2 * (4 - middle);
        float slip = half * down * Flight.FIN_AREA * Flight.FIN_LIFT * up;
        float mx = still * (n[TURN] * bx - n[TURN_CALM] * s[Flight.WX]) - (first + slip) * uy;
        float my = still * (n[TURN] * by - n[TURN_CALM] * s[Flight.WY]) + (first + 2 * slip) * ux;
        float gimbal = s[Flight.THRUST] * engine * Flight.GIMBAL * middle;
        float finX = 2 * grip * Flight.FIN_ANGLE * up;
        float finY = grip * Flight.FIN_ANGLE * up;
        float both = my / (finX + gimbal + 1e5f);
        ask[Flight.ASK_FIN_X] = Flight.limit(both);
        ask[Flight.ASK_GIMBAL_X] = Flight.limit(-both);
        both = mx / (finY + gimbal + 1e5f);
        ask[Flight.ASK_FIN_Y] = Flight.limit(-both);
        ask[Flight.ASK_GIMBAL_Y] = Flight.limit(both);
        float roll = 2 * (x * y + w * q);
        ask[Flight.ASK_ROLL] = Flight.limit(-3 * roll - 4 * s[Flight.WZ]);
    }
    // end::turn[]

    // tag::yours[]
    /**
     * A person flies the last metres on three engines: the keys move the point that it flies to, and say how hard it brakes. The computer finds the lean
     * and the thrust for it.
     *
     * @param push 1 brakes: hard while it is fast, then ever softer, down to 2 m/s; 0 keeps the speed; -1 sinks faster
     * @param toX  where its catch points should go, in m from the middle of the arms
     */
    static void yours(float[] s, float[] day, float[] n, float[] ask, float push, float toX, float toY) {
        float up = Flight.FINS - Flight.middle(day[Flight.DRY], s[Flight.FUEL]);
        float height = TornadoMath.max(s[Flight.Z] + up - Flight.ARMS, 0);
        float awayX = clamp(toX - s[Flight.X] - up * 2 * (s[Flight.QX] * s[Flight.QZ] + s[Flight.QW] * s[Flight.QY]), 20);
        float awayY = clamp(toY - s[Flight.Y] - up * 2 * (s[Flight.QY] * s[Flight.QZ] - s[Flight.QW] * s[Flight.QX]), 20);
        float learn = n[LEARN] * Flight.THINK * Flight.STEP; // the push of the wind
        s[Flight.MEMORY_X] = clamp(s[Flight.MEMORY_X] + learn * clamp(awayX, 5), 0.4f);
        s[Flight.MEMORY_Y] = clamp(s[Flight.MEMORY_Y] + learn * clamp(awayY, 5), 0.4f);
        lean(s, day, n, ask, n[HOLD_3] * awayX - n[CALM_3] * s[Flight.VX] + s[Flight.MEMORY_X], n[HOLD_3] * awayY - n[CALM_3] * s[Flight.VY] + s[Flight.MEMORY_Y],
                TornadoMath.min(0.03f + n[LEAN_END] * height, 0.4f));

        float down = -s[Flight.VZ];
        float slower = push > 0 ? push * 0.6f * (down - 2) : 3 * push; // m/s2
        float drag = 0.5f * Flight.density(s[Flight.Z]) * down * down * Flight.FACE * 0.5f;
        float engine = Flight.ENGINE_VACUUM - Flight.ENGINE_AIR * Flight.pressure(s[Flight.Z]);
        ask[Flight.ASK_THRUST] = TornadoMath.max((day[Flight.DRY] + s[Flight.FUEL]) * (9.8f + slower) - drag, 0) / engine;
    }
    // end::yours[]

    private static float clamp(float value, float most) {
        return TornadoMath.min(TornadoMath.max(value, -most), most);
    }
}
