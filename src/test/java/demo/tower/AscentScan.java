package demo.tower;
final class AscentScan {
    public static void main(String[] a) {
        for (double lean = 62; lean <= 80; lean += 3) for (double up = -20; up <= 11; up += 6) {
            double lo = 5, hi = 80;
            for (int i = 0; i < 25; i++) { double mid = (lo + hi) / 2; if (Ascent.fly(new Ascent.Plan(lean, -8, up, mid, 0), 1000).booster().getLast().p()[0] > 200) lo = mid; else hi = mid; }
            var w = Ascent.fly(new Ascent.Plan(lean, -8, up, lo, 0), 1000);
            double top = 0; Ascent.Moment h = null;
            for (var m : w.booster()) { top = Math.max(top, m.height()); if (h == null && m.v()[2] < 0 && m.height() < 25000) h = m; }
            var e = w.booster().getLast();
            System.out.printf("lean %.0f up %.0f: apart h %.1f v %.0f | burn %.1f left %.0f t | top %.0f | at 25 km x %.0f v %.0f %.0f | end t %.0f v %.0f %.0f%n", lean, up, w.apart().height() / 1e3, w.apart().speed(), lo, e.fuel() / 1e3, top / 1e3, h.p()[0], h.v()[0], h.v()[2], e.time(), e.v()[0], e.v()[2]);
        }
    }
}
