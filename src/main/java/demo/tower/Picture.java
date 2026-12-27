package demo.tower;

import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** One ray for each dot, or a few: to the rocket, the tower, the ground, or the sky. Light is counted in numbers without a limit and becomes a picture at the end. */
final class Picture {

    // what is in the view
    static final int X = 0; // the eye
    static final int RIGHT = 3;
    static final int UP = 6;
    static final int AHEAD = 9;
    static final int LENS = 12; // tangent of half the angle across
    static final int TIME = 13; // s, for what flickers
    static final int EXPOSURE = 14;
    static final int SUN = 15; // to it
    static final int SUNLIGHT = 18; // its colour down here
    static final int ZENITH = 21; // light of the sky, for what lies in the shade
    static final int HORIZON = 24;
    static final int MOON = 27;
    static final int MOONLIGHT = 30; // how much, against the Sun
    static final int TURN = 31; // nine: from the star catalogue to the tower's axes
    static final int PLANETS = 40; // five times direction and brightness
    static final int LAMPS = 60; // around the pad, at night
    static final int OPEN = 61; // the arms
    static final int HIGH = 62;
    static final int SMOKE = 63; // how much, how wide, how high, and where
    static final int SAMPLES = 68;
    static final int FRAME = 69;
    static final int STARLIGHT = 70;
    static final int GROUND = 71; // m that the tower is away from here, to the west and to the south; not 0 means too far to see it
    static final int VIEW = 73;

    static final float FAR = 1e9f;
    static final float SHIFT = 0.13f; // the middle of the view lies a little higher than that of the picture: panels cover the lower end
    private static final int SOFT = 8; // dots, the size of a cell for the glow

    private Picture() {
    }

    private static float chance(int seed) {
        int h = seed * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA77;
        h ^= h >>> 13;
        return (h >>> 8) * 5.9604645e-8f;
    }

    /** Smooth noise, 0 to 1. */
    static float noise(float x, float y, float z) {
        float fx = TornadoMath.floor(x);
        float fy = TornadoMath.floor(y);
        float fz = TornadoMath.floor(z);
        int start = (int) fx * 73856093 + (int) fy * 19349663 + (int) fz * 83492791;
        float u = x - fx;
        float v = y - fy;
        float w = z - fz;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        w = w * w * (3 - 2 * w);
        float sum = 0;
        for (int i = 0; i < 8; i++) {
            int h = (start + (i & 1) * 73856093 + ((i >> 1) & 1) * 19349663 + (i >> 2) * 83492791) * 0x9E3779B1;
            h ^= h >>> 15;
            h *= 0x85EBCA77;
            h ^= h >>> 13;
            sum += (h >>> 8) * 5.9604645e-8f * ((i & 1) == 0 ? 1 - u : u) * (((i >> 1) & 1) == 0 ? 1 - v : v) * ((i >> 2) == 0 ? 1 - w : w);
        }
        return sum;
    }

    private static float rough(float x, float y, float z) {
        float sum = 0;
        for (int i = 0; i < 3; i++) {
            float fine = i == 0 ? 1 : i == 1 ? 2.1f : 4.3f;
            sum += (i == 0 ? 0.55f : i == 1 ? 0.28f : 0.17f) * noise(fine * x + 7 * i, fine * y, fine * z);
        }
        return sum;
    }

    // tag::walk[]
    /** Walks along a ray to one of the things. The ray is already in its axes. @return how far, or FAR */
    private static float walk(FloatArray things, int at, float ox, float oy, float oz, float dx, float dy, float dz, float most, int steps) {
        float high = (things.get(at + Shapes.KIND) == 1 ? Flight.LENGTH : Shapes.SHIP) + 1;
        // the part of the ray inside a cylinder around it
        float a = dx * dx + dy * dy;
        float b = ox * dx + oy * dy;
        float c = ox * ox + oy * oy - Shapes.REACH * Shapes.REACH;
        float root = b * b - a * c;
        if (root < 0) {
            return FAR;
        }
        root = TornadoMath.sqrt(root);
        float from = TornadoMath.max((-b - root) / (a + 1e-9f), 0);
        float to = TornadoMath.min((-b + root) / (a + 1e-9f), most);
        float slope = TornadoMath.abs(dz) < 1e-6f ? 1e-6f : dz;
        float z1 = (-3 - oz) / slope;
        float z2 = (high - oz) / slope;
        from = TornadoMath.max(from, TornadoMath.min(z1, z2));
        to = TornadoMath.min(to, TornadoMath.max(z1, z2));
        float t = from;
        for (int i = 0; i < steps && t < to; i++) {
            float d = Shapes.thing(ox + dx * t, oy + dy * t, oz + dz * t, things, at);
            if (d < 0.01f + t * 2e-5f) {
                return t;
            }
            t += d;
        }
        return FAR;
    }
    // end::walk[]

    private static float site(float x, float y, float z, FloatArray view) {
        float d = Shapes.tower(x, y, z, view.get(OPEN), view.get(HIGH));
        return x < -60 ? TornadoMath.min(d, Shapes.tanks(x, y, z)) : TornadoMath.min(d, TornadoMath.max(TornadoMath.abs(x + 118) - 30, 1));
    }

    private static float walkSite(FloatArray view, float ox, float oy, float oz, float dx, float dy, float dz, float most, int steps) {
        if (view.get(GROUND) != 0) {
            return FAR;
        }
        // a box around all of it
        float ix = 1 / (TornadoMath.abs(dx) < 1e-6f ? 1e-6f : dx);
        float iy = 1 / (TornadoMath.abs(dy) < 1e-6f ? 1e-6f : dy);
        float iz = 1 / (TornadoMath.abs(dz) < 1e-6f ? 1e-6f : dz);
        float x1 = (-135 - ox) * ix;
        float x2 = (16 - ox) * ix;
        float y1 = (-64 - oy) * iy;
        float y2 = (50 - oy) * iy;
        float z1 = -oz * iz;
        float z2 = (160 - oz) * iz;
        float from = TornadoMath.max(TornadoMath.max(TornadoMath.min(x1, x2), TornadoMath.min(y1, y2)), TornadoMath.max(TornadoMath.min(z1, z2), 0));
        float to = TornadoMath.min(TornadoMath.min(TornadoMath.max(x1, x2), TornadoMath.max(y1, y2)), TornadoMath.min(TornadoMath.max(z1, z2), most));
        float t = from;
        for (int i = 0; i < steps && t < to; i++) {
            float d = site(ox + dx * t, oy + dy * t, oz + dz * t, view);
            if (d < 0.02f + t * 5e-5f) {
                return t;
            }
            t += d * 0.9f;
        }
        return FAR;
    }

    /** Along the ray through the fire below a thing. Adds to the light. */
    private static void fire(FloatArray things, int at, float ox, float oy, float oz, float dx, float dy, float dz, float most, float time, float shake, float[] light) {
        float power = things.get(at + Shapes.FIRE);
        if (power <= 0.05f) {
            return;
        }
        float thin = things.get(at + Shapes.THIN);
        float rings = things.get(at + Shapes.RINGS);
        float size = TornadoMath.sqrt(power / 33);
        float wide = (rings + 0.8f) * (1.25f - 0.2f * size);
        float open = 0.035f + 0.75f * thin * thin;
        float along = (62 + 95 * size) * (1 + 1.6f * thin);
        float most1 = wide * 1.6f + along * open + 2;
        float a = dx * dx + dy * dy;
        float b = ox * dx + oy * dy;
        float c = ox * ox + oy * oy - most1 * most1;
        float root = b * b - a * c;
        if (root < 0) {
            return;
        }
        root = TornadoMath.sqrt(root);
        float slope = TornadoMath.abs(dz) < 1e-6f ? 1e-6f : dz;
        float z1 = -oz / slope;
        float z2 = (-along - oz) / slope;
        float from = TornadoMath.max(TornadoMath.max((-b - root) / (a + 1e-9f), 0), TornadoMath.min(z1, z2));
        float to = TornadoMath.min(TornadoMath.min((-b + root) / (a + 1e-9f), most), TornadoMath.max(z1, z2));
        if (from >= to) {
            return;
        }
        int steps = 28;
        float step = (to - from) / steps;
        for (int i = 0; i < steps; i++) {
            float t = from + (i + shake) * step;
            float x = ox + dx * t;
            float y = oy + dy * t;
            float down = -(oz + dz * t);
            float r = TornadoMath.sqrt(x * x + y * y);
            float w = wide * (1 - 0.25f * TornadoMath.min(down / (6 * wide), 1) * (1 - thin)) + down * open;
            float q = r / w;
            float end = down / along;
            float body = TornadoMath.exp(-q * q * 2.2f) * (1 - end) * (1 - end);
            float wave = down / (wide * (2.6f + 6 * thin));
            float beads = 1 + 0.9f * (1 - thin) * TornadoMath.exp(-wave * 0.45f) * TornadoMath.cos(6.2831853f * wave) * TornadoMath.exp(-q * q * 3);
            float stir = 0.55f + 0.9f * noise(x * 0.35f, y * 0.35f, down * 0.09f + time * 14);
            float dense = body * beads * stir * (wide * wide) / (w * w) * step * (1.7f - 0.7f * size) * (1 - 0.65f * thin);
            float old = TornadoMath.clamp(end * 1.5f + q * 0.35f, 0, 1); // it cools from white over orange
            light[0] += dense * (3.4f - 1.1f * old - 2.3f * thin);
            light[1] += dense * (2.4f - 1.6f * old - 1.3f * thin);
            light[2] += dense * (1.9f - 1.65f * old - 0.1f * thin);
        }
    }

    // tag::plasma[]
    /** The Ship is so fast that the air before its belly glows, and what glows is left behind. */
    private static void plasma(float hot, float ox, float oy, float oz, float dx, float dy, float dz, float most, float time, float shake, float[] light) {
        // a box around the glow, in the axes of the Ship: the belly looks to plus x
        float ix = 1 / (TornadoMath.abs(dx) < 1e-6f ? 1e-6f : dx);
        float iy = 1 / (TornadoMath.abs(dy) < 1e-6f ? 1e-6f : dy);
        float iz = 1 / (TornadoMath.abs(dz) < 1e-6f ? 1e-6f : dz);
        float x1 = (-170 - ox) * ix;
        float x2 = (12 - ox) * ix;
        float y1 = (-30 - oy) * iy;
        float y2 = (30 - oy) * iy;
        float z1 = (-22 - oz) * iz;
        float z2 = (76 - oz) * iz;
        float from = TornadoMath.max(TornadoMath.max(TornadoMath.min(x1, x2), TornadoMath.min(y1, y2)), TornadoMath.max(TornadoMath.min(z1, z2), 0));
        float to = TornadoMath.min(TornadoMath.min(TornadoMath.max(x1, x2), TornadoMath.max(y1, y2)), TornadoMath.min(TornadoMath.max(z1, z2), most));
        if (from >= to) {
            return;
        }
        int steps = 40;
        float step = (to - from) / steps;
        for (int i = 0; i < steps; i++) {
            float t = from + (i + shake) * step;
            float x = ox + dx * t;
            float y = oy + dy * t;
            float z = oz + dz * t;
            float back = TornadoMath.max(-x, 0);
            float wide = 6.5f + 0.09f * back;
            float end = TornadoMath.max(TornadoMath.max(-z, z - Shapes.SHIP), 0) / (3 + 0.1f * back);
            float side = y / wide;
            float round = TornadoMath.sqrt(TornadoMath.max(x, 0) * TornadoMath.max(x, 0) + y * y) - 4.6f; // how far before the hull
            float shell = x > -1 ? 1.6f * TornadoMath.exp(-TornadoMath.abs(round) * 0.8f) : 0;
            float wake = x < 2 ? 0.16f * TornadoMath.exp(-back * 0.022f) * TornadoMath.exp(-(TornadoMath.abs(side) - 0.75f) * (TornadoMath.abs(side) - 0.75f) * 5) : 0;
            float stir = 0.4f + 1.2f * noise(x * 0.10f + time * 9, y * 0.22f, z * 0.16f);
            float dense = hot * (shell + wake * stir) * TornadoMath.exp(-end * end) * step * 0.35f;
            float old = TornadoMath.min(back * 0.03f, 1);
            light[0] += dense * (1.5f - 0.3f * old);
            light[1] += dense * (0.62f - 0.25f * old);
            light[2] += dense * (0.5f + 0.25f * old);
        }
    }
    // end::plasma[]

    /** What a mirror would show in this direction: a sky of two colours, and the ground. */
    private static float mirror(FloatArray view, float up, int k) {
        if (up > 0) {
            float part = TornadoMath.sqrt(TornadoMath.min(up, 1));
            return view.get(HORIZON + k) * (1 - part) + view.get(ZENITH + k) * part;
        }
        float ground = (view.get(ZENITH + k) + view.get(SUNLIGHT + k) * TornadoMath.max(view.get(SUN + 2), 0) * 0.25f) * 0.25f;
        float part = TornadoMath.min(-up * 6, 1);
        return view.get(HORIZON + k) * (1 - part) + ground * part;
    }

    /** Stars, planets, Moon, Sun and the Milky Way in this direction. */
    private static void heaven(FloatArray view, FloatArray stars, IntArray first, IntArray list, IntArray milky, float dx, float dy, float dz, float dot, float[] light) {
        float ex = view.get(TURN) * dx + view.get(TURN + 3) * dy + view.get(TURN + 6) * dz;
        float ey = view.get(TURN + 1) * dx + view.get(TURN + 4) * dy + view.get(TURN + 7) * dz;
        float ez = view.get(TURN + 2) * dx + view.get(TURN + 5) * dy + view.get(TURN + 8) * dz;
        float ra = TornadoMath.atan2(ey, ex) * 57.29578f;
        float dec = TornadoMath.asin(TornadoMath.clamp(ez, -1, 1)) * 57.29578f;
        ra = ra < 0 ? ra + 360 : ra;
        int cell = TornadoMath.min((int) (dec + 90), 179) * 360 + TornadoMath.min((int) ra, 359);
        float strong = view.get(STARLIGHT);
        float narrow = 1 / (dot * dot * 1.3f);
        int to = first.get(cell + 1);
        for (int i = first.get(cell); i < to; i++) {
            int s = Sky.STAR * list.get(i);
            float ax = ex - stars.get(s);
            float ay = ey - stars.get(s + 1);
            float az = ez - stars.get(s + 2);
            float off = (ax * ax + ay * ay + az * az) * narrow;
            if (off < 60) {
                float flux = stars.get(s + 3);
                float shine = strong * TornadoMath.pow(flux, 0.62f) * (TornadoMath.exp(-off) + 0.012f * TornadoMath.min(flux, 1) / (0.4f + off));
                light[0] += shine * stars.get(s + 4);
                light[1] += shine * stars.get(s + 5);
                light[2] += shine * stars.get(s + 6);
            }
        }
        for (int p = 0; p < 5; p++) {
            int s = PLANETS + 4 * p;
            float ax = dx - view.get(s);
            float ay = dy - view.get(s + 1);
            float az = dz - view.get(s + 2);
            float off = (ax * ax + ay * ay + az * az) * narrow;
            if (off < 200) {
                float flux = view.get(s + 3);
                float shine = strong * TornadoMath.pow(flux, 0.62f) * (TornadoMath.exp(-off * 0.8f) + 0.012f / (0.4f + off));
                light[0] += shine;
                light[1] += shine * (p == 2 ? 0.55f : 0.93f);
                light[2] += shine * (p == 2 ? 0.35f : 0.8f);
            }
        }
        float mx = (0.5f - (ra > 180 ? ra - 360 : ra) / 360) * Sky.MILKY_WIDTH - 0.5f;
        float my = TornadoMath.max((90 - dec) / 180 * Sky.MILKY_HEIGHT - 0.5f, 0);
        int left = (int) TornadoMath.floor(mx);
        int top = TornadoMath.min((int) my, Sky.MILKY_HEIGHT - 2);
        float u = mx - left;
        float v = TornadoMath.min(my - top, 1);
        for (int i = 0; i < 4; i++) {
            int column = (left + (i & 1) + Sky.MILKY_WIDTH) % Sky.MILKY_WIDTH;
            int colour = milky.get((top + (i >> 1)) * Sky.MILKY_WIDTH + column);
            float weight = ((i & 1) == 0 ? 1 - u : u) * ((i >> 1) == 0 ? 1 - v : v) * strong * 0.11f;
            for (int k = 0; k < 3; k++) {
                float c = ((colour >> (16 - 8 * k)) & 255) / 255f;
                c = TornadoMath.max(c - 0.09f, 0);
                light[k] += weight * c * c * (k == 2 ? 1.1f : 1);
            }
        }
        // the Moon: a ball that the Sun shines on
        float cos = dx * view.get(MOON) + dy * view.get(MOON + 1) + dz * view.get(MOON + 2);
        if (cos > 0.99998f) {
            float px = (dx - cos * view.get(MOON)) / 0.00452f;
            float py = (dy - cos * view.get(MOON + 1)) / 0.00452f;
            float pz = (dz - cos * view.get(MOON + 2)) / 0.00452f;
            float r = px * px + py * py + pz * pz;
            if (r < 1) {
                float to1 = TornadoMath.sqrt(1 - r);
                float lit = (px - to1 * view.get(MOON)) * view.get(SUN) + (py - to1 * view.get(MOON + 1)) * view.get(SUN + 1) + (pz - to1 * view.get(MOON + 2)) * view.get(SUN + 2);
                float seas = 0.55f + 0.6f * rough(px * 2.2f + 5, py * 2.2f + 9, pz * 2.2f);
                float shine = (TornadoMath.sqrt(TornadoMath.max(lit, 0)) * seas + 0.006f) * strong * 2;
                for (int k = 0; k < 3; k++) {
                    light[k] = shine * (k == 2 ? 0.9f : 1);
                }
            }
        }
        float sun = dx * view.get(SUN) + dy * view.get(SUN + 1) + dz * view.get(SUN + 2);
        if (sun > 0.999985f) { // a little larger than it is
            for (int k = 0; k < 3; k++) {
                light[k] += 3000;
            }
        }
    }

    /** Sun, Moon, sky, lamps and fire on a surface. */
    private static void shade(FloatArray view, FloatArray things, float x, float y, float z, float nx, float ny, float nz, float sun, float[] colour, float metal, float dx, float dy, float dz, float[] light) {
        float s = TornadoMath.max(nx * view.get(SUN) + ny * view.get(SUN + 1) + nz * view.get(SUN + 2), 0) * sun;
        float m = TornadoMath.max(nx * view.get(MOON) + ny * view.get(MOON + 1) + nz * view.get(MOON + 2), 0) * view.get(MOONLIGHT);
        float back = 2 * (dx * nx + dy * ny + dz * nz);
        float rx = dx - back * nx;
        float ry = dy - back * ny;
        float rz = dz - back * nz;
        float shine = TornadoMath.max(rx * view.get(SUN) + ry * view.get(SUN + 1) + rz * view.get(SUN + 2), 0);
        shine = TornadoMath.pow(shine, 60) * 4 * sun;
        // lamps on masts, warm white
        float lamps = 0;
        if (view.get(LAMPS) > 0 && z < 1000) {
            for (int i = 0; i < 4; i++) {
                float lx = (i < 2 ? 75 : -45) - x;
                float ly = ((i & 1) == 0 ? 70 : -70) - y;
                float lz = 30 - z;
                float d = lx * lx + ly * ly + lz * lz + 60;
                lamps += TornadoMath.max(nx * lx + ny * ly + nz * lz, 0) / TornadoMath.sqrt(d) * 520 / d;
            }
            lamps *= view.get(LAMPS);
        }
        float fire = 0;
        for (int i = 0; i < Shapes.THINGS; i++) {
            int at = i * Shapes.THING;
            float power = things.get(at + Shapes.FIRE);
            if (power > 0.05f && things.get(at + Shapes.KIND) > 0) {
                float size = TornadoMath.sqrt(power / 33);
                float away = 14 + 26 * size; // the middle of the flame
                float lx = view.get(X) + things.get(at) - away * things.get(at + 9) - x;
                float ly = view.get(X + 1) + things.get(at + 1) - away * things.get(at + 10) - y;
                float lz = TornadoMath.max(view.get(X + 2) + things.get(at + 2) - away * things.get(at + 11), 6) - z;
                float d = lx * lx + ly * ly + lz * lz + 150;
                fire += TornadoMath.max(nx * lx + ny * ly + nz * lz + 3, 0) / TornadoMath.sqrt(d) * 900 * power * (1 - 0.75f * things.get(at + Shapes.THIN)) / d;
            }
        }
        for (int k = 0; k < 3; k++) {
            float day = view.get(SUNLIGHT + k);
            float around = mirror(view, nz * 0.5f + 0.35f, k);
            float dull = colour[k] * (0.3183f * (day * s + Air.SUN * m * (k == 2 ? 1.15f : 0.95f)) + around * (0.65f + 0.35f * nz) + lamps * (k == 0 ? 1 : k == 1 ? 0.88f : 0.7f) + fire * (k == 0 ? 1 : k == 1 ? 0.62f : 0.32f));
            float bright = mirror(view, rz, k) + shine * day * 0.3183f + (lamps * 0.5f + fire * (k == 0 ? 1 : k == 1 ? 0.62f : 0.32f) * 0.6f);
            light[k] = dull * (1 - metal) + metal * bright * (0.35f + colour[k] * 0.5f);
        }
    }

    /** Is the way to the Sun free? */
    private static float free(FloatArray view, FloatArray things, float x, float y, float z) {
        float sx = view.get(SUN);
        float sy = view.get(SUN + 1);
        float sz = view.get(SUN + 2);
        if (sz < -0.02f) {
            return z > 5000 ? 1 : 0;
        }
        for (int i = 0; i < Shapes.THINGS; i++) {
            int at = i * Shapes.THING;
            if (things.get(at + Shapes.KIND) > 0 && things.get(at + Shapes.KIND) < 3) {
                float qx = x - view.get(X) - things.get(at);
                float qy = y - view.get(X + 1) - things.get(at + 1);
                float qz = z - view.get(X + 2) - things.get(at + 2);
                if (walk(things, at, qx * things.get(at + 3) + qy * things.get(at + 4) + qz * things.get(at + 5), qx * things.get(at + 6) + qy * things.get(at + 7) + qz * things.get(at + 8),
                        qx * things.get(at + 9) + qy * things.get(at + 10) + qz * things.get(at + 11), sx * things.get(at + 3) + sy * things.get(at + 4) + sz * things.get(at + 5),
                        sx * things.get(at + 6) + sy * things.get(at + 7) + sz * things.get(at + 8), sx * things.get(at + 9) + sy * things.get(at + 10) + sz * things.get(at + 11), 3000, 40) < FAR) {
                    return 0;
                }
            }
        }
        return z < 170 && walkSite(view, x, y, z, sx, sy, sz, 1500, 48) < FAR ? 0 : 1;
    }

    // tag::rays[]
    /** On the GPU: the light that comes to each dot. */
    static void rays(KernelContext context, FloatArray view, FloatArray things, FloatArray stars, IntArray first, IntArray list, IntArray milky, FloatArray seen, int width, int height) {
        int column = context.globalIdx;
        int row = context.globalIdy;
        int dot = row * width + column;
        float[] light = new float[3];
        float[] air = new float[6];
        float[] colour = new float[3];
        float r = 0;
        float g = 0;
        float b = 0;
        int samples = (int) view.get(SAMPLES);
        float lens = view.get(LENS);
        for (int n = 0; n < samples; n++) {
            int seed = dot * 7 + n * 131 + (int) view.get(FRAME) * 6151;
            float jx = samples == 1 ? 0.5f : (n + chance(seed)) / samples;
            float jy = samples == 1 ? 0.5f : ((n * 2 + 1) % samples + chance(seed + 1)) / samples;
            float across = ((column + jx) / width * 2 - 1) * lens;
            float over = (1 - SHIFT - (row + jy) / height * 2) * lens * height / width;
            float dx = view.get(AHEAD) + across * view.get(RIGHT) + over * view.get(UP);
            float dy = view.get(AHEAD + 1) + across * view.get(RIGHT + 1) + over * view.get(UP + 1);
            float dz = view.get(AHEAD + 2) + across * view.get(RIGHT + 2) + over * view.get(UP + 2);
            float size = 1 / TornadoMath.sqrt(dx * dx + dy * dy + dz * dz);
            dx *= size;
            dy *= size;
            dz *= size;
            ray(view, things, stars, first, list, milky, dx, dy, dz, 2 * lens / width, chance(seed + 2), light, air, colour);
            r += TornadoMath.min(light[0], 400);
            g += TornadoMath.min(light[1], 400);
            b += TornadoMath.min(light[2], 400);
        }
        seen.set(3 * dot, r / samples);
        seen.set(3 * dot + 1, g / samples);
        seen.set(3 * dot + 2, b / samples);
    }
    // end::rays[]

    private static void ray(FloatArray view, FloatArray things, FloatArray stars, IntArray first, IntArray list, IntArray milky, float dx, float dy, float dz, float dot, float shake, float[] light, float[] air, float[] colour) {
        float ex = view.get(X);
        float ey = view.get(X + 1);
        float ez = view.get(X + 2);
        light[0] = 0;
        light[1] = 0;
        light[2] = 0;
        // the ground, which is round
        float b = ex * dx + ey * dy + (ez + Air.EARTH) * dz;
        float c = ex * ex + ey * ey + ez * ez + 2 * Air.EARTH * ez;
        float root = b * b - c;
        float t = root > 0 && b < 0 ? c / (-b + TornadoMath.sqrt(root)) : FAR;
        int what = t < FAR ? 1 : 0;
        // the things
        int which = 0;
        for (int i = 0; i < Shapes.THINGS; i++) {
            int at = i * Shapes.THING;
            if (things.get(at + Shapes.KIND) > 0 && things.get(at + Shapes.KIND) < 3) {
                float qx = -things.get(at);
                float qy = -things.get(at + 1);
                float qz = -things.get(at + 2);
                float hit = walk(things, at, qx * things.get(at + 3) + qy * things.get(at + 4) + qz * things.get(at + 5), qx * things.get(at + 6) + qy * things.get(at + 7) + qz * things.get(at + 8),
                        qx * things.get(at + 9) + qy * things.get(at + 10) + qz * things.get(at + 11), dx * things.get(at + 3) + dy * things.get(at + 4) + dz * things.get(at + 5),
                        dx * things.get(at + 6) + dy * things.get(at + 7) + dz * things.get(at + 8), dx * things.get(at + 9) + dy * things.get(at + 10) + dz * things.get(at + 11), t, 110);
                if (hit < t) {
                    t = hit;
                    what = 2;
                    which = at;
                }
            }
        }
        float near = walkSite(view, ex, ey, ez, dx, dy, dz, t, 140);
        if (near < t) {
            t = near;
            what = 3;
        }
        float x = ex + dx * t;
        float y = ey + dy * t;
        float z = ez + dz * t;
        if (what == 0) {
            heaven(view, stars, first, list, milky, dx, dy, dz, dot, light);
        } else {
            // where the surface looks to
            float[] n = air; // free until the air is asked
            n[0] = 0;
            n[1] = 0;
            n[2] = 1;
            float metal = 0;
            boolean surface = true;
            if (what == 1) {
                surface = ground(view, x, y, dx, dy, dz, t, dot, light, colour, n);
            } else if (what == 2) {
                metal = hull(things, which, dx, dy, dz, t, light, colour, n);
            } else {
                float e = 0.03f + t * 1e-4f;
                for (int k = 0; k < 6; k++) {
                    float way = (k & 1) == 0 ? e : -e;
                    int axis = k >> 1;
                    float d = site(x + (axis == 0 ? way : 0), y + (axis == 1 ? way : 0), z + (axis == 2 ? way : 0), view);
                    n[axis] = (k & 1) == 0 ? d : n[axis] - d;
                }
                float s = 1 / TornadoMath.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2] + 1e-12f);
                n[0] *= s;
                n[1] *= s;
                n[2] *= s;
                float stain = 0.8f + 0.3f * noise(x * 0.4f, y * 0.4f, z * 0.15f);
                boolean tank = x < -60;
                colour[0] = (tank ? 0.75f : 0.16f) * stain;
                colour[1] = (tank ? 0.76f : 0.165f) * stain;
                colour[2] = (tank ? 0.77f : 0.175f) * stain;
                metal = tank ? 0.05f : 0.12f;
            }
            if (surface) {
                float glow0 = light[0];
                float glow1 = light[1];
                float glow2 = light[2];
                float sun = what == 1 && x * x + y * y > 6e6f ? (view.get(SUN + 2) > 0 ? 1 : 0) : free(view, things, x + n[0] * 0.15f, y + n[1] * 0.15f, z + n[2] * 0.15f);
                shade(view, things, x, y, z, n[0], n[1], n[2], sun, colour, metal, dx, dy, dz, light);
                light[0] += glow0;
                light[1] += glow1;
                light[2] += glow2;
            }
        }
        if (t > 900) {
            clouds(view, ex, ey, ez, dx, dy, dz, t, dot, light, colour);
        } else {
            colour[0] = 0;
        }
        // the air between, or all of it
        float far = what == 0 ? FAR : t;
        Air.look(ex, ey, ez, dx, dy, dz, far, view.get(SUN), view.get(SUN + 1), view.get(SUN + 2), ez > Air.TOP ? 48 : what == 0 ? 28 : 14, ez > Air.TOP ? 0.3f + 0.4f * shake : 0.5f, air);
        float veil = 1;
        if (what == 0) { // in a bright sky there are no stars
            veil = TornadoMath.exp(-(air[0] + air[1] + air[2]) * view.get(EXPOSURE) * 9);
        }
        boolean sun = light[0] > 1000;
        for (int k = 0; k < 3; k++) {
            float night = what == 0 ? 0.0006f * TornadoMath.exp(-TornadoMath.max(ez, 0) / 9000) * (k == 2 ? 2.1f : k == 1 ? 1.15f : 0.8f) * (1 + 2.5f * TornadoMath.exp(-TornadoMath.max(dz, 0) * 7)) : 0;
            light[k] = light[k] * air[3 + k] * (sun ? 1 : veil) + air[k] + night;
        }
        if (what == 0 && colour[0] > 0) { // seen from below they cover the sky, from which half of the air's light comes
            float part = colour[0];
            for (int k = 0; k < 3; k++) {
                float day = view.get(SUNLIGHT + k) * TornadoMath.max(view.get(SUN + 2) + 0.05f, 0);
                float lit = day * 0.3f * (1 - 0.45f * part) + view.get(HORIZON + k) * 0.5f + view.get(ZENITH + k) * 0.6f;
                light[k] = light[k] * (1 - part) + part * (lit * air[3 + k] + 0.45f * air[k]);
            }
        }
        smoke(view, things, ex, ey, ez, dx, dy, dz, t, shake, light);
        for (int i = 0; i < Shapes.THINGS; i++) {
            int at = i * Shapes.THING;
            if (things.get(at + Shapes.KIND) > 0 && things.get(at + Shapes.KIND) < 3) {
                float qx = -things.get(at);
                float qy = -things.get(at + 1);
                float qz = -things.get(at + 2);
                fire(things, at, qx * things.get(at + 3) + qy * things.get(at + 4) + qz * things.get(at + 5), qx * things.get(at + 6) + qy * things.get(at + 7) + qz * things.get(at + 8),
                        qx * things.get(at + 9) + qy * things.get(at + 10) + qz * things.get(at + 11), dx * things.get(at + 3) + dy * things.get(at + 4) + dz * things.get(at + 5),
                        dx * things.get(at + 6) + dy * things.get(at + 7) + dz * things.get(at + 8), dx * things.get(at + 9) + dy * things.get(at + 10) + dz * things.get(at + 11), t, view.get(TIME), shake, light);
                float hot = things.get(at + Shapes.HOT);
                if (hot > 0.01f && things.get(at + Shapes.KIND) == 2) {
                    plasma(hot, qx * things.get(at + 3) + qy * things.get(at + 4) + qz * things.get(at + 5), qx * things.get(at + 6) + qy * things.get(at + 7) + qz * things.get(at + 8),
                            qx * things.get(at + 9) + qy * things.get(at + 10) + qz * things.get(at + 11), dx * things.get(at + 3) + dy * things.get(at + 4) + dz * things.get(at + 5),
                            dx * things.get(at + 6) + dy * things.get(at + 7) + dz * things.get(at + 8), dx * things.get(at + 9) + dy * things.get(at + 10) + dz * things.get(at + 11), t, view.get(TIME), shake, light);
                }
            }
        }
    }

    /** A thin layer of clouds, 2 km up. Seen from above it covers the ground here; colour[0] says how much of the sky it covers. */
    private static void clouds(FloatArray view, float ex, float ey, float ez, float dx, float dy, float dz, float t, float dot, float[] light, float[] colour) {
        colour[0] = 0;
        float high = 2000;
        float b = ex * dx + ey * dy + (ez + Air.EARTH) * dz;
        float c = ex * ex + ey * ey + (ez - high) * (ez + high + 2 * Air.EARTH);
        float root = b * b - c;
        if (root < 0 || ez > high && b > 0) {
            return;
        }
        root = TornadoMath.sqrt(root);
        float far = ez > high ? c / (-b + root) : b < 0 ? -b + root : -c / (b + root);
        if (far > t || far < 0) {
            return;
        }
        float x = (ex + dx * far + view.get(GROUND)) * 0.00022f;
        float y = (ey + dy * far + view.get(GROUND + 1)) * 0.00022f;
        float big = noise(x * 0.12f + 3, y * 0.12f, 11);
        float cloud = rough(x + 20, y + 4, view.get(TIME) * 0.004f);
        float fine = TornadoMath.clamp(1.4f - far * dot * 0.004f, 0, 1);
        cloud += fine * 0.13f * (rough(x * 7, y * 7, 5) - 0.5f);
        float part = TornadoMath.clamp((cloud + 0.35f * (big - 0.5f) - 0.55f) * 6, 0, 1);
        part *= 0.92f * TornadoMath.min(TornadoMath.abs(dz) * 30, 1);
        if (part <= 0) {
            return;
        }
        if (ez <= high) {
            colour[0] = part;
            return;
        }
        for (int k = 0; k < 3; k++) {
            float day = view.get(SUNLIGHT + k) * TornadoMath.max(view.get(SUN + 2) + 0.03f, 0);
            light[k] = light[k] * (1 - part) + part * (day * 0.27f * (0.7f + 0.4f * cloud) + view.get(ZENITH + k) * 0.8f);
        }
    }

    /** Sea to the one side, sand, grass and the pad to the other. Not a map: only the coast is about where it is. */
    private static boolean ground(FloatArray view, float gx, float gy, float dx, float dy, float dz, float t, float dot, float[] light, float[] colour, float[] n) {
        float x = gx + view.get(GROUND);
        float y = gy + view.get(GROUND + 1);
        float wild = TornadoMath.clamp((TornadoMath.abs(y) - 2500) / 9000, 0, 1);
        float shore = 420 + 60 * noise(y * 0.0012f, 3, 5) + 14 * noise(y * 0.012f, 8, 1) + wild * (9000 * (noise(y * 0.00006f + 3, 1, 9) - 0.5f) + 1600 * (noise(y * 0.0005f, 4, 2) - 0.5f));
        float fine = TornadoMath.clamp(1.5f - t * dot * 0.8f, 0, 1); // what is smaller than a dot only makes noise
        float inland = shore - x; // behind the beach there are shallow bays
        float bay = inland < 2500 ? 0 : rough(x * 0.00016f + 5, y * 0.00011f, 3) + 0.25f * TornadoMath.exp(-inland / 30_000) - 0.68f;
        if (x > shore || bay > 0) {
            float time = view.get(TIME);
            float wide = 0.05f * TornadoMath.exp(-t * dot * 0.15f);
            float nx = wide * (noise(x * 0.09f + time * 0.35f, y * 0.05f, time * 0.3f) + fine * noise(x * 0.5f, y * 0.4f + time * 0.6f, time * 0.7f) - 0.5f - 0.5f * fine);
            float ny = wide * (noise(x * 0.07f, y * 0.08f + 40, time * 0.3f) + fine * noise(x * 0.45f + 9, y * 0.5f, time * 0.8f) - 0.5f - 0.5f * fine);
            float back = 2 * (dx * nx + dy * ny + dz);
            float rx = dx - back * nx;
            float ry = dy - back * ny;
            float rz = TornadoMath.abs(dz - back);
            float mirror = 0.02f + 0.98f * TornadoMath.pow(1 - TornadoMath.min(TornadoMath.abs(dz), 1), 5) * 0.75f;
            // the Sun, the Moon and the fire on waves that are smaller than what is drawn
            float hs = shineOnWaves(dx, dy, dz, view.get(SUN), view.get(SUN + 1), view.get(SUN + 2));
            float hm = shineOnWaves(dx, dy, dz, view.get(MOON), view.get(MOON + 1), view.get(MOON + 2)) * view.get(MOONLIGHT);
            float foam = TornadoMath.exp(-TornadoMath.abs(x - shore) * 0.05f) * (noise(x * 0.12f - time * 0.35f, y * 0.03f, time * 0.1f) > 0.62f ? 0.5f : 0);
            foam += fine * (noise(x * 0.06f, y * 0.12f, time * 0.12f) > 0.86f ? 0.12f : 0);
            for (int k = 0; k < 3; k++) {
                float deep = k == 0 ? 0.012f : k == 1 ? 0.045f : 0.06f;
                float day = view.get(SUNLIGHT + k);
                float lit = view.get(ZENITH + k) * 2 + day * TornadoMath.max(view.get(SUN + 2), 0) * 0.3183f;
                light[k] = lit * (deep + foam) + mirror(view, rz, k) * mirror + (hs * day + hm * Air.SUN) * mirror;
            }
            return false; // it is lit already
        }
        float big = 0.5f * rough(x * 0.004f, y * 0.004f, 2) + 0.5f * rough(x * 0.0005f + 3, y * 0.0005f, 6);
        float small = 0.5f + fine * (rough(x * 0.09f, y * 0.09f, 7) - 0.5f);
        float grass = TornadoMath.clamp((big - 0.47f) * 9 + (small - 0.5f) * 3, 0, 1) * TornadoMath.clamp((shore - 70 - x) / 60, 0, 1);
        float wet = TornadoMath.clamp((x - shore + 16) / 16, 0, 1);
        colour[0] = (0.40f * (1 - grass) + 0.105f * grass) * (0.75f + 0.5f * small) * (1 - 0.55f * wet);
        colour[1] = (0.345f * (1 - grass) + 0.125f * grass) * (0.75f + 0.5f * small) * (1 - 0.52f * wet);
        colour[2] = (0.25f * (1 - grass) + 0.055f * grass) * (0.75f + 0.5f * small) * (1 - 0.45f * wet);
        boolean road = TornadoMath.abs(y + 95 + 0.02f * x) < 5 && x < 60 || TornadoMath.abs(x + 70) < 4 && y < 80 && y > -95;
        if (TornadoMath.max(TornadoMath.abs(x + 25) - 85, TornadoMath.abs(y) - 78) < 0 || x < -85 && x > -150 && TornadoMath.abs(y) < 78 || road) {
            float slab = fine * (TornadoMath.abs(x * 0.1f - TornadoMath.floor(x * 0.1f) - 0.5f) > 0.485f || TornadoMath.abs(y * 0.1f - TornadoMath.floor(y * 0.1f) - 0.5f) > 0.485f ? 0.1f : 0);
            float burnt = 0.55f * TornadoMath.exp(-(x * x + y * y) / 900);
            float grey = (road ? 0.12f : 0.36f) * (0.85f + 0.3f * small) * (1 - burnt) - slab;
            colour[0] = grey;
            colour[1] = grey * 0.98f;
            colour[2] = grey * 0.94f;
        }
        n[0] = fine * 0.25f * (small - 0.5f);
        n[1] = -n[0];
        return true;
    }

    /** How bright a light is in a sea of small waves. */
    private static float shineOnWaves(float dx, float dy, float dz, float lx, float ly, float lz) {
        if (lz < 0.005f) {
            return 0;
        }
        float hx = lx - dx;
        float hy = ly - dy;
        float hz = lz - dz;
        float s = hz * hz / (hx * hx + hy * hy + hz * hz);
        float slope = (1 - s) / TornadoMath.max(s, 1e-4f);
        return TornadoMath.exp(-slope / 0.018f) / (4 * 0.0565f * s * s * TornadoMath.max(TornadoMath.abs(dz), 0.06f)) * TornadoMath.min(lz * 12, 1);
    }

    /** Steel, tiles, soot. */
    private static float hull(FloatArray things, int at, float dx, float dy, float dz, float t, float[] light, float[] colour, float[] n) {
        float qx = dx * t - things.get(at);
        float qy = dy * t - things.get(at + 1);
        float qz = dz * t - things.get(at + 2);
        float px = qx * things.get(at + 3) + qy * things.get(at + 4) + qz * things.get(at + 5);
        float py = qx * things.get(at + 6) + qy * things.get(at + 7) + qz * things.get(at + 8);
        float pz = qx * things.get(at + 9) + qy * things.get(at + 10) + qz * things.get(at + 11);
        float e = 0.02f + t * 3e-5f;
        for (int k = 0; k < 6; k++) {
            float way = (k & 1) == 0 ? e : -e;
            int axis = k >> 1;
            float d = Shapes.thing(px + (axis == 0 ? way : 0), py + (axis == 1 ? way : 0), pz + (axis == 2 ? way : 0), things, at);
            n[axis] = (k & 1) == 0 ? d : n[axis] - d;
        }
        float mx = n[0];
        float my = n[1];
        float mz = n[2];
        float r = TornadoMath.sqrt(px * px + py * py);
        boolean booster = things.get(at + Shapes.KIND) == 1;
        boolean skin = r < 4.7f && r > 1 && pz > 0.1f;
        float ring = pz / 1.83f;
        ring = ring - TornadoMath.floor(ring);
        float s = 1 / TornadoMath.sqrt(mx * mx + my * my + mz * mz + 1e-12f);
        mx *= s;
        my *= s;
        mz *= s;
        if (skin) { // the sheets of steel are not quite flat
            mz += (ring - 0.5f) * 0.05f + 0.05f * (noise(px * 0.9f, py * 0.9f, pz * 0.5f) - 0.5f);
        }
        float steel = 0.62f + 0.16f * noise(px * 0.7f, py * 0.7f, TornadoMath.floor(pz / 1.83f) * 3.1f);
        float metal = 0.72f;
        if (ring < 0.03f && skin) {
            steel *= 0.72f;
        }
        colour[0] = steel;
        colour[1] = steel * 0.99f;
        colour[2] = steel;
        if (booster) {
            float soot = TornadoMath.clamp(1 - pz / 24 + 0.5f * (noise(px * 0.6f, py * 0.6f, pz * 0.12f) - 0.5f), 0, 1) * 0.7f;
            if (pz > 69) {
                soot = 0.75f;
            }
            if (!skin) {
                soot = TornadoMath.max(soot, 0.55f);
            }
            metal *= 1 - 0.8f * soot;
            for (int k = 0; k < 3; k++) {
                colour[k] = colour[k] * (1 - soot) + soot * 0.07f;
            }
        } else if (px > -0.3f && pz > 0.5f) { // tiles
            float row = TornadoMath.floor(pz * 2.5f);
            float tile = 0.03f + 0.015f * chance((int) row * 91 + (int) TornadoMath.floor(TornadoMath.atan2(py, px) * 14 + row * 0.5f) * 57);
            metal = 0.04f;
            colour[0] = tile;
            colour[1] = tile;
            colour[2] = tile * 1.1f;
        }
        float nx = mx * things.get(at + 3) + my * things.get(at + 6) + mz * things.get(at + 9);
        float ny = mx * things.get(at + 4) + my * things.get(at + 7) + mz * things.get(at + 10);
        float nz = mx * things.get(at + 5) + my * things.get(at + 8) + mz * things.get(at + 11);
        float one = 1 / TornadoMath.sqrt(nx * nx + ny * ny + nz * nz);
        n[0] = nx * one;
        n[1] = ny * one;
        n[2] = nz * one;
        float hot = things.get(at + Shapes.HOT);
        if (hot > 0) {
            float first = booster ? TornadoMath.exp(-pz * 0.25f) : TornadoMath.max(mx, 0);
            light[0] += hot * first * 3;
            light[1] += hot * first * 0.9f;
            light[2] += hot * first * 0.35f;
        }
        if (pz < 0.1f && things.get(at + Shapes.FIRE) > 0.05f && r < things.get(at + Shapes.RINGS) + 0.8f) {
            light[0] += 25;
            light[1] += 18;
            light[2] += 12;
        }
        return metal;
    }

    /** Steam and dust around the pad. */
    private static void smoke(FloatArray view, FloatArray things, float wx, float wy, float ez, float dx, float dy, float dz, float most, float shake, float[] light) {
        float much = view.get(SMOKE);
        if (much <= 0.01f) {
            return;
        }
        float ex = wx - view.get(SMOKE + 3);
        float ey = wy - view.get(SMOKE + 4);
        float wide = view.get(SMOKE + 1);
        float high = view.get(SMOKE + 2);
        float a = dx * dx + dy * dy;
        float b = ex * dx + ey * dy;
        float c = ex * ex + ey * ey - wide * wide;
        float root = b * b - a * c;
        if (root < 0) {
            return;
        }
        root = TornadoMath.sqrt(root);
        float slope = TornadoMath.abs(dz) < 1e-6f ? 1e-6f : dz;
        float from = TornadoMath.max(TornadoMath.max((-b - root) / (a + 1e-9f), 0), TornadoMath.min(-ez / slope, (high - ez) / slope));
        float to = TornadoMath.min(TornadoMath.min((-b + root) / (a + 1e-9f), most), TornadoMath.max(-ez / slope, (high - ez) / slope));
        if (from >= to) {
            return;
        }
        int steps = 56;
        float step = (to - from) / steps;
        float time = view.get(TIME);
        float pass = 1;
        float r = 0;
        float g = 0;
        float bl = 0;
        for (int i = 0; i < steps && pass > 0.02f; i++) {
            float t = from + (i + shake) * step;
            float x = ex + dx * t;
            float y = ey + dy * t;
            float z = ez + dz * t;
            float away = TornadoMath.sqrt(x * x + y * y);
            float edge = away / wide;
            float roof = high * (0.35f + 0.65f * edge) * (1 - edge * edge * 0.7f);
            float cloud = rough((x - x / (away + 1) * time * 9) * 0.035f, (y - y / (away + 1) * time * 9) * 0.035f, z * 0.045f - time * 0.12f);
            float dense = (cloud - 0.32f - 0.35f * z / roof - 0.3f * edge * edge) * 0.32f * much;
            if (dense > 0) {
                float gone = 1 - TornadoMath.exp(-dense * step);
                float fire = 0;
                for (int k = 0; k < Shapes.THINGS; k++) {
                    int at = k * Shapes.THING;
                    float power = things.get(at + Shapes.FIRE);
                    if (power > 0.05f && things.get(at + Shapes.KIND) > 0) {
                        float lx = ex + things.get(at) - 20 * things.get(at + 9) - x;
                        float ly = ey + things.get(at + 1) - 20 * things.get(at + 10) - y;
                        float lz = ez + things.get(at + 2) - 20 * things.get(at + 11) - z;
                        fire += 260 * power / (lx * lx + ly * ly + lz * lz + 500);
                    }
                }
                float lit = 0.10f + 0.16f * TornadoMath.min(z / roof, 1);
                float sun = TornadoMath.max(view.get(SUN + 2) + 0.1f, 0);
                r += pass * gone * (view.get(SUNLIGHT) * lit * sun * 1.4f + view.get(ZENITH) * 0.8f + fire + view.get(LAMPS) * 0.10f);
                g += pass * gone * (view.get(SUNLIGHT + 1) * lit * sun * 1.4f + view.get(ZENITH + 1) * 0.8f + fire * 0.58f + view.get(LAMPS) * 0.09f);
                bl += pass * gone * (view.get(SUNLIGHT + 2) * lit * sun * 1.4f + view.get(ZENITH + 2) * 0.8f + fire * 0.27f + view.get(LAMPS) * 0.075f);
                pass *= 1 - gone;
            }
        }
        light[0] = light[0] * pass + r;
        light[1] = light[1] * pass + g;
        light[2] = light[2] * pass + bl;
    }

    /** The mean light of cells of 8 x 8 dots, for the glow around what is bright. */
    static void shrink(KernelContext context, FloatArray view, FloatArray seen, FloatArray small, int width, int height) {
        int cx = context.globalIdx;
        int cy = context.globalIdy;
        int wide = width / SOFT;
        float exposure = view.get(EXPOSURE);
        float weight = 1f / (SOFT * SOFT);
        for (int k = 0; k < 3; k++) {
            float sum = 0;
            for (int j = 0; j < SOFT; j++) {
                for (int i = 0; i < SOFT; i++) {
                    float v = seen.get(3 * ((cy * SOFT + j) * width + cx * SOFT + i) + k) * exposure;
                    sum += TornadoMath.min(TornadoMath.max(v - 0.9f, 0), 40);
                }
            }
            small.set(3 * (cy * wide + cx) + k, sum * weight);
        }
    }

    static void spread(KernelContext context, FloatArray from, FloatArray to, int step, int wide, int high) {
        int cx = context.globalIdx;
        int cy = context.globalIdy;
        float r = 0;
        float g = 0;
        float b = 0;
        float sum = 0;
        for (int j = -4; j <= 4; j++) {
            for (int i = -4; i <= 4; i++) {
                int x = TornadoMath.min(TornadoMath.max(cx + i * step, 0), wide - 1);
                int y = TornadoMath.min(TornadoMath.max(cy + j * step, 0), high - 1);
                float weight = TornadoMath.exp(-(i * i + j * j) * 0.16f);
                int at = 3 * (y * wide + x);
                r += weight * from.get(at);
                g += weight * from.get(at + 1);
                b += weight * from.get(at + 2);
                sum += weight;
            }
        }
        int at = 3 * (cy * wide + cx);
        to.set(at, r / sum);
        to.set(at + 1, g / sum);
        to.set(at + 2, b / sum);
    }

    /** From light to the numbers of a screen. */
    static void print(KernelContext context, FloatArray view, FloatArray seen, FloatArray glow, FloatArray wider, IntArray picture, int width, int height) {
        int column = context.globalIdx;
        int row = context.globalIdy;
        int dot = row * width + column;
        int wide = width / SOFT;
        int high = height / SOFT;
        float gx = TornadoMath.clamp((column + 0.5f) / SOFT - 0.5f, 0, wide - 1.001f);
        float gy = TornadoMath.clamp((row + 0.5f) / SOFT - 0.5f, 0, high - 1.001f);
        int left = (int) gx;
        int top = (int) gy;
        float u = gx - left;
        float v = gy - top;
        int right = TornadoMath.min(left + 1, wide - 1);
        int low = TornadoMath.min(top + 1, high - 1);
        float grain = (chance(dot * 3 + (int) view.get(FRAME) * 977) - 0.5f) / 200; // hides the steps in the dark sky
        int colour = 0xff000000;
        for (int k = 0; k < 3; k++) {
            float around = 0;
            for (int i = 0; i < 4; i++) {
                int at = 3 * (((i >> 1) == 0 ? top : low) * wide + ((i & 1) == 0 ? left : right)) + k;
                around += ((i & 1) == 0 ? 1 - u : u) * ((i >> 1) == 0 ? 1 - v : v) * (0.14f * glow.get(at) + 0.10f * wider.get(at));
            }
            float c = seen.get(3 * dot + k) * view.get(EXPOSURE) + around;
            c = c * (2.51f * c + 0.03f) / (c * (2.43f * c + 0.59f) + 0.14f); // the curve of film
            c = TornadoMath.pow(TornadoMath.clamp(c, 0, 1), 0.4545f) + grain;
            colour |= (int) (255 * TornadoMath.clamp(c, 0, 1) + 0.5f) << (8 * k);
        }
        picture.set(dot, colour);
    }
}
