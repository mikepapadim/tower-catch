package demo.tower;

/**
 * Where on the round Earth the picture is taken. Near the tower its axes are those of the tower; far away they stand upright there, because the numbers
 * of the GPU are too coarse to look a thousand kilometres around the curve.
 *
 * @param m three rows: east, north and up there, in the axes of the tower
 * @param east m along the ground from the tower
 */
record Place(double[] m, double east, double north) {

    static final Place TOWER = new Place(new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, 0, 0);
    private static final double FAR = 150_000; // m

    static Place below(double[] p) {
        if (Math.hypot(p[0], p[1]) < FAR) {
            return TOWER;
        }
        double[] up = {p[0], p[1], p[2] + Ascent.EARTH};
        double r = Ascent.length(up);
        for (int k = 0; k < 3; k++) {
            up[k] /= r;
        }
        double[] east = {1 - up[0] * up[0], -up[0] * up[1], -up[0] * up[2]};
        double size = Ascent.length(east);
        for (int k = 0; k < 3; k++) {
            east[k] /= size;
        }
        double[] north = Ascent.cross(up, east);
        return new Place(new double[] {east[0], east[1], east[2], north[0], north[1], north[2], up[0], up[1], up[2]}, Ascent.EARTH * Math.atan2(up[0], up[2]), Ascent.EARTH * Math.asin(up[1]));
    }

    double[] point(double[] p) {
        if (this == TOWER) {
            return p;
        }
        double[] q = Sky.apply(m, new double[] {p[0], p[1], p[2] + Ascent.EARTH});
        q[2] -= Ascent.EARTH;
        return q;
    }

    Mission.Pose pose(Mission.Pose pose) {
        if (this == TOWER) {
            return pose;
        }
        double[] a = new double[9];
        for (int i = 0; i < 3; i++) {
            double[] turned = Sky.apply(m, new double[] {pose.axes()[3 * i], pose.axes()[3 * i + 1], pose.axes()[3 * i + 2]});
            System.arraycopy(turned, 0, a, 3 * i, 3);
        }
        return new Mission.Pose(point(pose.foot()), a, point(pose.middle()), pose.fire(), pose.engines());
    }
}
