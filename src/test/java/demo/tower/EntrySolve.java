package demo.tower;

/** By hand: from where the Ship has to come back so that it arrives above the tower. */
final class EntrySolve {
    public static void main(String[] args) {
        double[] x = {Ascent.HOME.west(), Ascent.HOME.north()};
        double speed = args.length > 0 ? Double.parseDouble(args[0]) : Ascent.HOME.speed();
        double down = args.length > 1 ? Double.parseDouble(args[1]) : Ascent.HOME.down();
        double roll = args.length > 2 ? Double.parseDouble(args[2]) : Ascent.HOME.roll();
        for (int i = 0; i < 14; i++) {
            double[] f = miss(x, speed, down, roll);
            double[] a = miss(new double[] {x[0] + 200, x[1]}, speed, down, roll);
            double[] b = miss(new double[] {x[0], x[1] + 200}, speed, down, roll);
            double p = (a[0] - f[0]) / 200;
            double q = (b[0] - f[0]) / 200;
            double r = (a[1] - f[1]) / 200;
            double s = (b[1] - f[1]) / 200;
            double det = p * s - q * r;
            x[0] -= (s * f[0] - q * f[1]) / det;
            x[1] -= (p * f[1] - r * f[0]) / det;
        }
        var way = Ascent.entry(new Ascent.Home(x[0], x[1], speed, down, roll), 0, 7000);
        double[] f = miss(x, speed, down, roll);
        System.out.printf("west %.1f north %.1f, miss %.2f %.2f m%n", x[0], x[1], f[0], f[1]);
        double heat = 0;
        double most = 0;
        for (int i = 0; i < way.size(); i++) {
            var m = way.get(i);
            heat = Math.max(heat, Math.sqrt(Ascent.density(m.height())) * Math.pow(m.speed(), 3));
            if (i > 0) {
                var b = way.get(i - 1);
                most = Math.max(most, Math.abs(m.speed() - b.speed()) / (m.time() - b.time()) / 9.81);
            }
            if (i % 240 == 0 || i == way.size() - 1) {
                System.out.printf("%6.0f s %6.1f km %6.0f m/s  %7.0f km away  nose %.2f %.2f %.2f v %.0f %.0f %.0f%n", m.time(), m.height() / 1000, m.speed(), Math.hypot(m.p()[0], m.p()[1]) / 1000, m.nose()[0], m.nose()[1], m.nose()[2], m.v()[0], m.v()[1], m.v()[2]);
            }
        }
        System.out.printf("hottest %.3g, brakes with %.1f g at most%n", heat, most);
    }

    private static double[] miss(double[] x, double speed, double down, double roll) {
        var end = Ascent.entry(new Ascent.Home(x[0], x[1], speed, down, roll), 0, 7000).getLast();
        return new double[] {end.p()[0] + 500, end.p()[1]};
    }
}
