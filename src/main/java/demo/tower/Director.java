package demo.tower;

/** Holds the camera. It follows the flight by itself; what the visitor drags is added to that. */
final class Director {

    enum Shot {
        AUTO, CHASE, GROUND, TOWER, HULL
    }

    private static final double[] GROUND = {330, -310, 6}; // where the camera on the ground stands
    private static final double[] TOWER = {-17, 9.5, 153}; // on top of the tower

    Shot shot = Shot.AUTO;
    double turn; // degrees, by the visitor
    double tilt;
    double near = 1;
    private final double[] eye = new double[3];
    private final double[] to = new double[3];
    private double degrees = 50;
    private Shot last;

    double[] eye() {
        return eye;
    }

    double[] to() {
        return to;
    }

    double degrees() {
        return degrees;
    }

    private Shot auto(double time, double height, boolean live, boolean ship) {
        if (ship) {
            return live && height < 2600 ? Shot.GROUND : Shot.CHASE;
        }
        if (time < 16) {
            return Shot.GROUND;
        }
        return live && height < 2600 ? Shot.GROUND : live && height < 14_000 ? Shot.HULL : Shot.CHASE;
    }

    /** @param pose what it follows, @param length of it, @param seconds since the last picture, @param live the pilot flies */
    void follow(Mission.Pose pose, double length, double time, double seconds, boolean live, boolean ship) {
        double[] middle = new double[3];
        for (int k = 0; k < 3; k++) {
            middle[k] = pose.foot()[k] + 0.5 * length * pose.axes()[6 + k];
        }
        double height = middle[2];
        var now = shot == Shot.AUTO ? auto(time, height, live, ship) : ship && (shot == Shot.HULL || height > 100_000) ? Shot.CHASE : shot;
        double[] from = new double[3];
        double[] at = middle.clone();
        double wide;
        switch (now) {
            case GROUND -> {
                double a = Math.toRadians(turn);
                double far = Math.min(1, near < 1 ? near : 1);
                double x = GROUND[0] * far + 5 * (1 - far);
                double y = GROUND[1] * far;
                from[0] = x * Math.cos(a) - y * Math.sin(a);
                from[1] = x * Math.sin(a) + y * Math.cos(a);
                from[2] = Math.max(GROUND[2] + tilt * 6, 2);
                // near the ground it keeps the tower in view, higher up it follows
                double near1 = live ? Ascent.smooth((900 - height) / 700) : Ascent.smooth((420 - height) / 260);
                double[] site = {-4, 0, live ? 86 : 92};
                double part = near1 * (live ? 0.5 + 0.35 * Ascent.smooth((260 - height) / 150) : 0.9);
                for (int k = 0; k < 3; k++) {
                    at[k] = middle[k] * (1 - part) + site[k] * part;
                }
                double away = distance(from, middle);
                double all = live ? Math.max(200, 1.5 * Math.abs(height - 60) + 60) : 230;
                wide = Math.toDegrees(2 * Math.atan(Math.max(near1 * all, 190) * 0.85 / away)) * Math.max(near, 1);
                wide = Math.clamp(wide, 3, 75);
            }
            case TOWER -> {
                System.arraycopy(TOWER, 0, from, 0, 3);
                if (height > 150) {
                    at = middle;
                } else {
                    at[0] = 2;
                    at[1] = 0;
                    at[2] = Math.min(height, 100);
                }
                wide = Math.clamp(80 * near, 20, 100);
            }
            case HULL -> { // on the side of the booster, below its nose
                double[] x = {pose.axes()[0], pose.axes()[1], pose.axes()[2]};
                double[] y = {pose.axes()[3], pose.axes()[4], pose.axes()[5]};
                double[] z = {pose.axes()[6], pose.axes()[7], pose.axes()[8]};
                double a = Math.toRadians(38 + turn);
                for (int k = 0; k < 3; k++) {
                    double side = Math.cos(a) * x[k] + Math.sin(a) * y[k];
                    from[k] = pose.foot()[k] + 12.5 * side + (length + 9) * z[k];
                    at[k] = pose.foot()[k] + 3.5 * side + (20 - tilt) * z[k];
                }
                wide = Math.clamp(74 * near, 20, 100);
            }
            default -> {
                double a = Math.toRadians(-70 + turn + 24 * Math.sin((time - 80) / (ship ? 110 : 40)));
                double b = Math.toRadians(Math.clamp((height > 30_000 ? ship && time > 10_000 ? -4 : 14 : 4) + tilt, -30, 85));
                double far = (time < 157 ? 215 : ship ? time > 10_000 ? 135 : 115 : 150) * near;
                from[0] = middle[0] + far * Math.cos(a) * Math.cos(b);
                from[1] = middle[1] + far * Math.sin(a) * Math.cos(b);
                from[2] = Math.max(middle[2] + far * Math.sin(b), 2);
                wide = 50;
                if (!ship && time > Ascent.APART - 6 && time < 157) { // both stages
                    double part = Ascent.smooth((time - Ascent.APART + 6) / 4);
                    for (int k = 0; k < 3; k++) {
                        at[k] += part * 38 * pose.axes()[6 + k] * Math.max(0, 1 - Math.max(time - Ascent.APART - 4, 0) / 6);
                    }
                }
            }
        }
        // a change of place is a cut, everything else is smooth
        double part = now == last && now != Shot.HULL ? 1 - Math.exp(-seconds * 6) : 1;
        double[] moved = {from[0] - eye[0], from[1] - eye[1], from[2] - eye[2]};
        boolean rides = now == Shot.CHASE || now == Shot.HULL; // it moves with the rocket, so nothing lags behind
        for (int k = 0; k < 3; k++) {
            eye[k] += rides ? moved[k] : part * moved[k];
            to[k] = at[k];
        }
        degrees = now == last ? degrees + part * (wide - degrees) : wide;
        last = now;
    }

    private static double distance(double[] a, double[] b) {
        return Ascent.length(new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]});
    }
}
