package demo.tower;

/** Finds the plan for the way up and back: aims at 150 m from the arms and at the time of Flight 16. */
final class AscentSolve {

    public static void main(String[] a) {
        double[] x = {62, -15, 40, 0};
        double lean = x[0];
        double low = 20;
        double high = 60;
        for (int i = 0; i < 30; i++) {
            x[2] = (low + high) / 2;
            if (miss(lean, x)[0] > 0) {
                low = x[2];
            } else {
                high = x[2];
            }
        }
        for (int round = 0; round < 30; round++) {
            double[] miss = miss(lean, x);
            if (round > 25) {
                System.out.printf("%.4f %.4f %.4f %.4f: miss %.2f m %.2f m %.3f s%n", lean, x[1], x[2], x[3], miss[0], miss[1], miss[2]);
            }
            double[] step = {0, 0.05, 0.02, 0.02};
            double[][] slope = new double[3][3];
            for (int j = 1; j < 4; j++) {
                double[] y = x.clone();
                y[j] += step[j];
                double[] other = miss(lean, y);
                for (int i = 0; i < 3; i++) {
                    slope[i][j - 1] = (other[i] - miss[i]) / step[j];
                }
            }
            double[] by = solve(slope, miss);
            for (int j = 1; j < 4; j++) {
                x[j] -= 0.7 * Math.clamp(by[j - 1], -2, 2);
            }
        }
        var way = Ascent.fly(new Ascent.Plan(lean, -8, x[1], x[2], x[3]), Ascent.HANDOVER);
        AscentTry.say(way.apart());
        AscentTry.say(way.booster().getLast());
        System.out.println("top " + way.booster().stream().mapToDouble(Ascent.Moment::height).max().getAsDouble());
        System.exit(0);
    }

    private static double[] miss(double lean, double[] x) {
        var end = Ascent.fly(new Ascent.Plan(lean, -8, x[1], x[2], x[3]), 1500).booster().getLast();
        return new double[] {end.p()[0] - 250, end.p()[1], end.time() - 364};
    }

    private static double[] solve(double[][] m, double[] b) {
        double d = det(m[0], m[1], m[2], 0, 1, 2);
        var out = new double[3];
        for (int j = 0; j < 3; j++) {
            var c = new double[][] {m[0].clone(), m[1].clone(), m[2].clone()};
            for (int i = 0; i < 3; i++) {
                c[i][j] = b[i];
            }
            out[j] = det(c[0], c[1], c[2], 0, 1, 2) / d;
        }
        return out;
    }

    private static double det(double[] a, double[] b, double[] c, int i, int j, int k) {
        return a[i] * (b[j] * c[k] - b[k] * c[j]) - a[j] * (b[i] * c[k] - b[k] * c[i]) + a[k] * (b[i] * c[j] - b[j] * c[i]);
    }
}
