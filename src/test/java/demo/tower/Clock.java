package demo.tower;

/** By hand: how long one flight takes in plain Java. */
final class Clock {
    public static void main(String[] args) {
        for (int r = 0; r < 6; r++) {
            long t = System.nanoTime();
            for (int i = 0; i < 16; i++) {
                Tuning.fly(Pilot.NUMBERS, 700_000 + i, Weather.Season.HARD);
            }
            System.out.printf("%.1f ms a flight%n", (System.nanoTime() - t) / 16e6);
        }
    }
}
