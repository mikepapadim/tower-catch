package demo.tower;

/** By hand: finds the Ship's way to a round orbit. */
final class ShipSolve {
    static final double HIGH = 195_000;

    public static void main(String[] args) {
        var apart = Ascent.fly(Ascent.BOOK, Ascent.HANDOVER).apart();
        double speed = Math.sqrt(3.986004e14 / (Ascent.EARTH + HIGH));
        double[] x = {0.6, 0.0016};
        double[] step = {1e-4, 1e-6};
        for (int i = 0; i < 25; i++) {
            double[] f = miss(apart, x, speed);
            double[] a = miss(apart, new double[] {x[0] + step[0], x[1]}, speed);
            double[] b = miss(apart, new double[] {x[0], x[1] + step[1]}, speed);
            double p = (a[0] - f[0]) / step[0];
            double q = (b[0] - f[0]) / step[1];
            double r = (a[1] - f[1]) / step[0];
            double s = (b[1] - f[1]) / step[1];
            double det = p * s - q * r;
            x[0] -= 0.6 * (s * f[0] - q * f[1]) / det;
            x[1] -= 0.6 * (p * f[1] - r * f[0]) / det;
        }
        var way = Ascent.ship(apart, x[0], x[1], speed);
        var end = way.getLast();
        double[] orbit = Ascent.orbit(end.p(), end.v());
        System.out.printf("up %.6f less %.8f speed %.2f: miss %.1f m, %.2f m/s; ends at %.1f s with %.1f t left, orbit %.1f x %.1f km%n", x[0], x[1], speed, miss(apart, x, speed)[0], miss(apart, x, speed)[1],
                end.time(), end.fuel() / 1000, orbit[0] / 1000, orbit[1] / 1000);
        for (int i = 0; i < way.size(); i += 200) {
            var m = way.get(i);
            System.out.printf("%6.1f s %7.1f km %7.0f m/s %5.1f t%n", m.time(), m.height() / 1000, m.speed(), m.fuel() / 1000);
        }
    }

    private static double[] miss(Ascent.Moment apart, double[] x, double speed) {
        var end = Ascent.ship(apart, x[0], x[1], speed).getLast();
        double[] r = {end.p()[0], end.p()[1], end.p()[2] + Ascent.EARTH};
        double rise = (r[0] * end.v()[0] + r[1] * end.v()[1] + r[2] * end.v()[2]) / Ascent.length(r);
        return new double[] {end.height() - HIGH, rise};
    }
}
