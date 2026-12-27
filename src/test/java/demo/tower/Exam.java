package demo.tower;

import java.nio.file.Path;

/** The last test, on days that neither pilot has seen: seeds from 6,000,000. Both fly the same days. */
final class Exam {

    public static void main(String[] args) throws Exception {
        float[] brain = Practice.load(Path.of(args.length > 0 ? args[0] : "src/main/resources/" + (Tuning.SHIP ? "ship.bin" : "booster.bin") + ""));
        try (var fleet = new Fleet(4096, Tuning.SHIP)) {
            for (int i = 0; i < brain.length; i++) {
                fleet.brain.set(i, brain[i]);
            }
            var seasons = new Weather.Season[] {Weather.Season.NORMAL, Weather.Season.HARD, new Weather.Season(9, 40, 4, 0), new Weather.Season(5, 25, 1.5f, 3), new Weather.Season(14, 60, 7, 5)};
            long seed = 6_000_000;
            for (var season : seasons) {
                fleet.shape.set(Fleet.BRAIN, 0);
                double hand = Practice.rate(fleet, season, seed);
                double left = fuel(fleet);
                fleet.shape.set(Fleet.BRAIN, 1);
                double net = Practice.rate(fleet, season, seed);
                System.out.printf("%s: by hand %.2f%% (%.1f t left), network %.2f%% (%.1f t left)%n", season, 100 * hand, left, 100 * net, fuel(fleet));
                seed += 100_000;
            }
        }
        System.exit(0);
    }

    private static double fuel(Fleet fleet) {
        double sum = 0;
        for (int i = 0; i < fleet.flights; i++) {
            sum += fleet.end.get(Flight.FUEL * fleet.flights + i);
        }
        return sum / fleet.flights / 1000;
    }
}
