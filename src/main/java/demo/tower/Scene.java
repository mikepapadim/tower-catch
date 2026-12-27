package demo.tower;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** Sets the light, the camera and the stages for a picture. */
final class Scene {

    private static final float[][] EXPOSURES = {{-90, 7}, {-14, 7}, {-8, 4.5f}, {-4, 2.2f}, {0, 1.1f}, {5, 0.6f}, {20, 0.4f}, {90, 0.34f}}; // by the height of the Sun, by eye

    private final FloatArray view;
    private final FloatArray things;
    private final double[] eye = new double[3];
    private float base = 1;
    private float smoke;
    private float smokeWide = 60;

    Scene(Eye eye) {
        this(eye.view, eye.things);
    }

    Scene(FloatArray view, FloatArray things) {
        this.view = view;
        this.things = things;
        view.set(Picture.HIGH, Flight.ARMS);
        view.set(Picture.SAMPLES, 2);
    }

    void eye(double[] at, double[] to, double degrees) {
        double[] a = {to[0] - at[0], to[1] - at[1], to[2] - at[2]};
        double size = Math.max(Ascent.length(a), 1e-6);
        for (int k = 0; k < 3; k++) {
            a[k] /= size;
        }
        // upright is away from the middle of the Earth
        double[] up = {at[0], at[1], at[2] + Ascent.EARTH};
        double[] right = Ascent.cross(a, up);
        double wide = Math.max(Ascent.length(right), 1e-6);
        for (int k = 0; k < 3; k++) {
            right[k] /= wide;
        }
        double[] over = Ascent.cross(right, a);
        for (int k = 0; k < 3; k++) {
            eye[k] = at[k];
            view.set(Picture.X + k, (float) at[k]);
            view.set(Picture.AHEAD + k, (float) a[k]);
            view.set(Picture.RIGHT + k, (float) right[k]);
            view.set(Picture.UP + k, (float) over[k]);
        }
        view.set(Picture.LENS, (float) Math.tan(Math.toRadians(degrees / 2)));
    }

    void place(Place place) {
        view.set(Picture.GROUND, (float) place.east());
        view.set(Picture.GROUND + 1, (float) place.north());
    }

    /** Light for things at this height. */
    void light(Sky.Moment sky, double height) {
        double[] sun = sky.sun().to();
        double[] moon = sky.moon().to();
        for (int k = 0; k < 3; k++) {
            view.set(Picture.SUN + k, (float) sun[k]);
            view.set(Picture.MOON + k, (float) moon[k]);
        }
        float h = (float) Math.max(height, 0);
        float sx = (float) sun[0];
        float sy = (float) sun[1];
        float sz = (float) sun[2];
        float night = 0.0009f;
        var out = new float[6];
        float[] zenith = new float[3];
        float[] horizon = new float[3];
        Air.look(0, 0, h + 2, 0.1f, 0, 0.995f, Picture.FAR, sx, sy, sz, 16, 0.5f, out);
        for (int k = 0; k < 3; k++) {
            zenith[k] = out[k] + night;
        }
        for (int i = 0; i < 8; i++) {
            double way = i * Math.PI / 4;
            Air.look(0, 0, h + 2, (float) (0.98 * Math.cos(way)), (float) (0.98 * Math.sin(way)), 0.2f, Picture.FAR, sx, sy, sz, 16, 0.5f, out);
            for (int k = 0; k < 3; k++) {
                horizon[k] += (Math.min(out[k], 6) + 1.5f * night) / 8;
            }
        }
        for (int k = 0; k < 3; k++) {
            view.set(Picture.SUNLIGHT + k, Air.SUN * Air.arrives(h, sz, k));
            view.set(Picture.ZENITH + k, zenith[k]);
            view.set(Picture.HORIZON + k, horizon[k]);
        }
        view.set(Picture.MOONLIGHT, moon[2] > 0 ? (float) (4e-4 * sky.moon().part() * Math.min(moon[2] * 5, 1)) : 0); // the real one is a hundred times weaker
        for (int k = 0; k < 9; k++) {
            view.set(Picture.TURN + k, (float) sky.turn()[k]);
        }
        for (int p = 0; p < 5; p++) {
            var planet = sky.planets().get(p);
            for (int k = 0; k < 3; k++) {
                view.set(Picture.PLANETS + 4 * p + k, (float) planet.to()[k]);
            }
            view.set(Picture.PLANETS + 4 * p + 3, (float) Math.pow(10, -0.4 * planet.magnitude()));
        }
        float degrees = (float) (sky.sun().height() + Math.toDegrees(Math.acos(Air.EARTH / (Air.EARTH + h)))); // from high up the Sun sets later
        view.set(Picture.LAMPS, Math.clamp((3 - degrees) / 6, 0, 1));
        int i = 0;
        while (i < EXPOSURES.length - 2 && degrees > EXPOSURES[i + 1][0]) {
            i++;
        }
        float part = Math.clamp((degrees - EXPOSURES[i][0]) / (EXPOSURES[i + 1][0] - EXPOSURES[i][0]), 0, 1);
        base = (float) Math.exp(Math.log(EXPOSURES[i][1]) * (1 - part) + Math.log(EXPOSURES[i + 1][1]) * part);
    }

    void nothing(int which) {
        things.set(which * Shapes.THING + Shapes.KIND, 0);
        things.set(which * Shapes.THING + Shapes.FIRE, 0);
    }

    /**
     * @param foot the lowest point of the stage in the world
     * @param axes its x, y and z axes, nine numbers
     * @param fire engines at full power
     * @param rings how many engines burn
     */
    void put(int which, int kind, double[] foot, double[] axes, double fire, double rings, double hot, float... flaps) {
        int at = which * Shapes.THING;
        for (int k = 0; k < 3; k++) {
            things.set(at + k, (float) (foot[k] - eye[k]));
        }
        for (int k = 0; k < 9; k++) {
            things.set(at + Shapes.AXES + k, (float) axes[k]);
        }
        things.set(at + Shapes.KIND, kind);
        things.set(at + Shapes.FIRE, (float) fire);
        things.set(at + Shapes.RINGS, rings > 13 ? 4 : rings > 5 ? 2.7f : 1.2f);
        float air = foot[2] > 90_000 ? 0 : Flight.pressure((float) Math.max(foot[2], 0));
        things.set(at + Shapes.THIN, (float) Math.clamp(-Math.log10(air + 1e-4) / 3, 0, 1));
        things.set(at + Shapes.HOT, (float) hot);
        for (int k = 0; k < flaps.length; k++) {
            things.set(at + Shapes.FLAPS + k, flaps[k]);
        }
    }

    /** x, y and z axes of a stage from its turning. */
    static double[] axes(double w, double x, double y, double z) {
        return new double[] {1 - 2 * (y * y + z * z), 2 * (x * y + w * z), 2 * (x * z - w * y), 2 * (x * y - w * z), 1 - 2 * (x * x + z * z), 2 * (y * z + w * x), 2 * (x * z + w * y), 2 * (y * z - w * x),
                1 - 2 * (x * x + y * y)};
    }

    /** x, y and z axes of a stage that points there, turned as little as possible. */
    static double[] axes(double[] nose) {
        double w = Math.sqrt(Math.max((1 + nose[2]) / 2, 1e-9));
        return w < 0.01 ? new double[] {1, 0, 0, 0, -1, 0, nose[0], nose[1], nose[2]} : axes(w, -nose[1] / (2 * w), nose[0] / (2 * w), 0);
    }

    /** Steam around the pad: more while a fire is near, and then it drifts away. */
    void steam(double seconds, double fire, double height, double[] middle) {
        double near = fire * Math.exp(-Math.max(height - 25, 0) / 60);
        smoke += (float) ((Math.min(near / 6, 1.2) - smoke) * Math.min(seconds * (near > 1 ? 0.8 : 0.07), 1));
        smokeWide = near > 1 ? (float) Math.min(smokeWide + seconds * 22, 330) : (float) Math.min(smokeWide + seconds * 5, 420);
        if (smoke < 0.02) {
            smokeWide = 60;
        }
        smoke(smoke, smokeWide);
        view.set(Picture.SMOKE + 3, (float) middle[0]);
        view.set(Picture.SMOKE + 4, (float) middle[1]);
    }

    void clear() {
        smoke = 0;
        smokeWide = 60;
    }

    void smoke(float much, float wide) {
        view.set(Picture.SMOKE, much);
        view.set(Picture.SMOKE + 1, wide);
        view.set(Picture.SMOKE + 2, 20 + wide * 0.22f);
    }

    /** The last thing before a picture. @param open rad, the arms */
    void time(double time, int frame, double open) {
        float fire = 0;
        for (int i = 0; i < Shapes.THINGS; i++) {
            int at = i * Shapes.THING;
            float far = things.get(at) * things.get(at) + things.get(at + 1) * things.get(at + 1) + things.get(at + 2) * things.get(at + 2);
            fire += things.get(at + Shapes.FIRE) / 33 * Math.min(1, 3e6f / (far + 1));
        }
        float exposure = base / (1 + 0.5f * base * Math.min(fire * 1.5f, 1));
        view.set(Picture.EXPOSURE, exposure);
        view.set(Picture.STARLIGHT, 2.2f / base);
        view.set(Picture.TIME, (float) (time % 1000));
        view.set(Picture.FRAME, frame & 0xfff);
        view.set(Picture.OPEN, (float) open);
    }
}
