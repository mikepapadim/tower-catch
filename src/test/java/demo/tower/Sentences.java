package demo.tower;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * How many sentences does the language model understand? {@code Sentences 1}: twenty that were written before it was asked for the first time; 12 were right, and
 * the form was changed after them. {@code Sentences 2}: twenty others, written after that change and before anyone asked them.
 */
final class Sentences {

    private record Case(String text, Predicate<Wish.Answer> right) {
    }

    private static Predicate<Wish.Answer> all(String go, Integer lost, Mission.Pilots pilot, Float from) {
        return a -> Objects.equals(a.go(), go) && Objects.equals(a.lost(), lost) && a.pilot() == pilot && Objects.equals(a.from(), from);
    }

    private static boolean between(Number n, double low, double high) {
        return n != null && n.doubleValue() >= low && n.doubleValue() <= high;
    }

    private static final List<Case> FIRST = List.of(
            new Case("Launch at dusk, strong sea wind, lose two engines", all("launch", 2, null, 90f).and(a -> between(a.hour(), 17.8, 18.5) && between(a.wind(), 10, 16))),
            new Case("Show me the booster catch at night", all("catch", null, null, null).and(a -> between(a.hour(), 19, 24) && a.wind() == null)),
            new Case("Catch the ship at sunrise with no wind", all("dive", null, null, null).and(a -> between(a.hour(), 6.8, 7.8) && between(a.wind(), 0, 0))),
            new Case("I want to land the booster myself", a -> "yours".equals(a.go())),
            new Case("re-entry please", all("entry", null, null, null).and(a -> a.wind() == null && a.hour() == null)),
            new Case("storm from the north with three dead engines", a -> Objects.equals(a.lost(), 3) && Objects.equals(a.from(), 0f) && between(a.wind(), 18, 22)),
            new Case("15 m/s wind from the south-west, start at 14:30", a -> between(a.wind(), 15, 15) && Objects.equals(a.from(), 225f) && between(a.hour(), 14.5, 14.5)),
            new Case("launch at noon on the 4th of July", all("launch", null, null, null).and(a -> a.date() != null && a.date().endsWith("-07-04") && between(a.hour(), 11.5, 14))),
            new Case("let the classic pilot catch the booster in strong gusts", all("catch", null, Mission.Pilots.HAND, null).and(a -> between(a.gusts(), 5, 12))),
            new Case("midnight launch in winter wind, neural network flying", all("launch", null, Mission.Pilots.NETWORK, null).and(a -> between(a.hour(), 0, 0))),
            new Case("start with the stage separation", all("staging", null, null, null)),
            new Case("take the ship to orbit", all("orbit", null, null, null)),
            new Case("five engines fail during the booster landing", all("catch", 5, null, null)),
            new Case("a calm morning launch", all("launch", null, null, null).and(a -> between(a.hour(), 7.2, 12) && between(a.wind(), 0, 4))),
            new Case("Starte in der Abenddämmerung bei Sturm aus Westen", all("launch", null, null, 270f).and(a -> between(a.hour(), 17, 18.5) && between(a.wind(), 18, 22))),
            new Case("Attrape le vaisseau au coucher du soleil", all("dive", null, null, null).and(a -> between(a.hour(), 17, 18.2))),
            new Case("Εκτόξευση τα μεσάνυχτα με δύο χαλασμένους κινητήρες", all("launch", 2, null, null).and(a -> between(a.hour(), 0, 0))),
            new Case("Lanzamiento al mediodía con viento fuerte del este", all("launch", null, null, 90f).and(a -> between(a.hour(), 11, 13.5) && between(a.wind(), 10, 16))),
            new Case("the ship comes down in light wind from the land, one engine off", all("dive", 1, null, 270f).and(a -> between(a.wind(), 1, 5))),
            new Case("what is the capital of France?", all(null, null, null, null).and(a -> a.hour() == null && a.wind() == null && a.date() == null)));

    private static final List<Case> SECOND = List.of(
            new Case("Lift off at sunset with a light breeze from the south", all("launch", null, null, 180f).and(a -> between(a.hour(), 17, 18) && between(a.wind(), 1, 5))),
            new Case("the booster lands at midnight, four engines broken", all("catch", 4, null, null).and(a -> between(a.hour(), 0, 0))),
            new Case("Can the network land the ship in a storm?", all("dive", null, Mission.Pilots.NETWORK, null).and(a -> between(a.wind(), 18, 22))),
            new Case("let me steer", a -> "yours".equals(a.go())),
            new Case("Show the re-entry at dawn", all("entry", null, null, null).and(a -> between(a.hour(), 6, 7.5))),
            new Case("20 m/s from the west", all(null, null, null, 270f).and(a -> between(a.wind(), 20, 20))),
            new Case("a winter launch on 12 January at 7:15", all("launch", null, null, null).and(a -> a.date() != null && a.date().endsWith("-01-12") && between(a.hour(), 7.25, 7.25))),
            new Case("hand-written program, booster catch, no gusts", all("catch", null, Mission.Pilots.HAND, null).and(a -> between(a.gusts(), 0, 0))),
            new Case("go to where the two stages separate, at noon", all("staging", null, null, null).and(a -> between(a.hour(), 11.5, 13))),
            new Case("ship to orbit in the morning", all("orbit", null, null, null).and(a -> between(a.hour(), 7.2, 12))),
            new Case("everything calm, no wind at all", a -> a.go() == null && a.lost() == null && between(a.wind(), 0, 0)),
            new Case("one engine fails when the ship lands at night", all("dive", 1, null, null).and(a -> between(a.hour(), 19, 24))),
            new Case("strong gusts and wind from the sea in the afternoon", all(null, null, null, 90f).and(a -> between(a.gusts(), 5, 12) && between(a.hour(), 12.5, 17))),
            new Case("launch in August, 9 m/s wind from the north-east", all("launch", null, null, 45f).and(a -> a.date() != null && a.date().contains("-08-") && between(a.wind(), 9, 9))),
            new Case("Lande den Booster bei Sonnenaufgang ohne Wind", all("catch", null, null, null).and(a -> between(a.hour(), 6.8, 7.8) && between(a.wind(), 0, 0))),
            new Case("Lancement à midi avec trois moteurs en panne", all("launch", 3, null, null).and(a -> between(a.hour(), 11.5, 13))),
            new Case("Πιάσε το διαστημόπλοιο το ηλιοβασίλεμα", all("dive", null, null, null).and(a -> between(a.hour(), 17, 18.2))),
            new Case("Atrapa la nave de noche con viento del oeste", all("dive", null, null, 270f).and(a -> between(a.hour(), 19, 24))),
            new Case("I would like to catch the booster on my own at dusk", a -> "yours".equals(a.go()) && between(a.hour(), 17.5, 18.5)),
            new Case("How do I bake bread?", all(null, null, null, null).and(a -> a.hour() == null && a.wind() == null && a.date() == null)));

    public static void main(String[] args) throws Exception {
        var language = new Language();
        language.hear("launch"); // reads the form
        int right = 0;
        double seconds = 0;
        var cases = args.length > 0 && args[0].equals("1") ? FIRST : SECOND;
        for (var one : cases) {
            long start = System.nanoTime();
            var answer = language.hear(one.text);
            seconds += (System.nanoTime() - start) / 1e9;
            boolean ok = answer != null && one.right.test(answer);
            right += ok ? 1 : 0;
            System.out.printf("%s  %s  %s%n", ok ? "ok   " : "WRONG", one.text, ok ? "" : answer);
        }
        System.out.printf("%d of %d right, %.1f s each; asked on %s%n", right, cases.size(), seconds / cases.size(), LocalDate.now(Studio.HERE));
        System.exit(0);
    }
}
