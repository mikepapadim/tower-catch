package demo.tower;

final class AscentTry {
    public static void main(String[] a) {
        double lean = Double.parseDouble(a[0]);
        double up = Double.parseDouble(a[1]);
        double lo = 5;
        double hi = 60;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            var way = Ascent.fly(new Ascent.Plan(lean, -8, up, mid, 0), 1000);
            if (way.booster().getLast().p()[0] > 200) lo = mid; else hi = mid;
        }
        var way = Ascent.fly(new Ascent.Plan(lean, -8, up, lo, 0), 1000);
        System.out.printf("burn %.2f%n", lo);
        for (var m : way.together()) if (Math.round(m.time() * 20) % 400 == 0) say(m);
        say(way.apart());
        double top = 0;
        for (var m : way.booster()) { top = Math.max(top, m.height()); if (Math.round(m.time() * 20) % 300 == 0 || m == way.booster().getLast()) say(m); }
        System.out.println("top " + top);
        for (var m : way.booster()) if (m.v()[2] < 0 && m.height() < 25000) { say(m); break; }
    }
    static void say(Ascent.Moment m) {
        System.out.printf("t %6.1f x %8.0f y %7.0f h %7.0f  v %6.0f %6.0f %6.0f  |v| %5.0f nose %.2f %.2f fuel %5.0f t%n", m.time(), m.p()[0], m.p()[1], m.height(), m.v()[0], m.v()[1], m.v()[2], m.speed(), m.nose()[0], m.nose()[2], m.fuel() / 1000);
    }
}
