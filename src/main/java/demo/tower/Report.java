package demo.tower;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;

/**
 * The flight in a few words. The model gets what was measured. Its answer only counts if each number in it was measured, and stands in a sentence about the
 * same thing, if it names no causes and gives no opinions, and if the end is the right one. That catches much, not everything, so the page says whose words they are.
 */
final class Report {

    /** @param words a sentence that uses a number of this fact needs one of them */
    record Fact(String text, String... words) {
    }

    // tag::report[]
    static final SystemMessage TASK = SystemMessage.from("""
            You comment on a simulated rocket flight, after it has ended. You get what was measured, in the order in which it happened.
            Retell it in two or three short sentences, like a calm commentator, in the same order. The last sentence says how it ended.
            Say only what the facts say, with their words for each number, and numbers in digits, as they are there. Do not say why something happened. Do not judge: nothing is hard, safe, fast or good.
            You may leave facts out. No heading, no list.""");

    /** @return null if the answer says something that was not measured */
    static String ask(ChatModel model, List<Fact> facts, boolean caught) {
        String said = model.chat(UserMessage.from(String.join("\n", facts.stream().map(Fact::text).toList()))).aiMessage().text().strip();
        return honest(said, facts, caught) ? said : null;
    }

    static boolean honest(String said, List<Fact> facts, boolean caught) {
        boolean end = false;
        for (String sentence : said.toLowerCase(Locale.ROOT).split("(?<=[.!?])\\s+")) {
            for (String number : numbers(sentence)) {
                if (facts.stream().noneMatch(f -> numbers(f.text).contains(number) && has(sentence, f.words))) {
                    return false;
                }
            }
            if (has(sentence, JUDGES) || has(sentence, "fail", "dead", "broken") && has(sentence, "engine") && numbers(sentence).isEmpty()) {
                return false;
            }
            boolean other = has(sentence, "network would", "network, from", "network from");
            boolean good = has(sentence, "caught", "catch") && !has(sentence, "not caught", "not catch", "missed", "never");
            boolean bad = has(sentence, "not caught", "not catch", "missed", "lost", "crash", "hit", "struck", "striking");
            if (!other && (caught ? bad : good)) {
                return false;
            }
            end |= !other && (caught ? good : bad);
        }
        return end;
    }
    // end::report[]

    static List<Fact> facts(Studio.News flight) {
        var s = flight.settings();
        var facts = new ArrayList<Fact>();
        String craft = flight.ship() ? "Ship" : "booster";
        facts.add(new Fact(switch (s.pilot()) {
            case NETWORK -> "The neural network flew the " + craft + ".";
            case HAND -> "The classic program, written by hand, flew the " + craft + ".";
            case YOU -> "The visitor flew the " + craft + " with the keyboard.";
        }));
        facts.add(new Fact(String.format(Locale.ROOT, "The wind blew with %.0f m/s, in gusts of %.1f m/s more.", s.wind(), s.gusts()), "wind", "gust"));
        int most = flight.ship() ? 3 : 13;
        int dead = 0;
        for (int i = 0; i < most; i++) {
            dead += s.works()[i] ? 0 : 1;
        }
        if (dead > 0) {
            facts.add(new Fact("%d of the %d engines for the landing were dead.".formatted(dead, most), "engine"));
        }
        for (var event : flight.events()) {
            Matcher burn = BURN.matcher(event.what());
            Matcher gust = GUST.matcher(event.what());
            if (burn.find()) {
                facts.add(new Fact("Its engines lit for the landing at a height of %s, when it fell with %s.".formatted(burn.group(1), burn.group(2)), "engine", "burn", "lit ", "ignit", "fell", "descend"));
            } else if (gust.find()) {
                facts.add(new Fact("The visitor pushed it with a gust of %s.".formatted(gust.group(1)), "gust", "push"));
            }
        }
        boolean caught = flight.end() == Flight.CAUGHT;
        Matcher good = CAUGHT.matcher(flight.result());
        if (caught && good.find()) {
            facts.add(new Fact("At the end the arms of the tower caught the %s, %s from the middle of the arms, while it sank with %s, and %s of fuel were left.".formatted(craft, good.group(1), good.group(2), good.group(3)), "caught",
                    "catch", "arms", "middle", "fuel", "sank", "sink"));
        } else {
            facts.add(new Fact("At the end the %s was not caught. %s.".formatted(craft, flight.result()), "caught", "missed", "lost", "hit", "crash", "middle", "fast"));
        }
        if (!flight.rival().isEmpty()) {
            facts.add(new Fact("The neural network would have done this from the same place in the same wind: " + flight.rival() + ".", "network"));
        }
        return facts;
    }

    /** Words for causes and opinions, which nobody has measured. */
    private static final String[] JUDGES = {"because", "due to", "caus", "difficult", "hard", "challeng", "safe", "impact", "perfect", "success", "allow", "prevent", "result", "unfortunate", "unused", "high speed"};
    private static final List<String> WORDS = List.of("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen");
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,.:]*");
    private static final Pattern BURN = Pattern.compile("^(?:Landing burn at|Engines on, to turn upright:) ([\\d,]+ m)(?: and|,) (\\d+ m/s)$");
    private static final Pattern GUST = Pattern.compile("^A gust of (\\d+ m/s)$");
    private static final Pattern CAUGHT = Pattern.compile("^Caught: ([\\d.]+ m) from the middle, ([\\d.]+ m/s) down, ([\\d.]+ t)");

    private static boolean has(String sentence, String... words) {
        for (String word : words) {
            if (sentence.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> numbers(String text) {
        var all = new HashSet<String>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (WORDS.contains(word)) {
                all.add("" + WORDS.indexOf(word));
            }
        }
        NUMBER.matcher(text).results().forEach(m -> all.add(m.group().replaceAll("[,.:]+$", "").replace(",", "")));
        return all;
    }

    private Report() {
    }
}
