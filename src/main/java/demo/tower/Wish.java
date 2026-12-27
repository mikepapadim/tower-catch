package demo.tower;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * What a sentence asks for. A language model in jinfer, on the CPU, only fills in a form; this code turns it into the same settings that the sliders have,
 * works out the hour from the Sun, and drops whatever makes no sense.
 */
final class Wish {

    /**
     * What the sentence says; the rest is null.
     *
     * @param hour in Texas
     * @param from degrees, 0 is north
     * @param go "launch", "staging", "catch", "orbit", "entry", "dive" or "yours"
     */
    public record Answer(String date, Double hour, Float wind, Float from, Float gusts, Integer lost, Mission.Pilots pilot, String go) {
    }

    // tag::wish[]
    static final SystemMessage FORM = SystemMessage.from("""
            Someone says how they want to see a rocket fly. Answer with JSON on one line and nothing else. Leave out every field the sentence says nothing about.
            craft: ship if the sentence has the word ship, spaceship or upper stage, in any language; booster if it has booster or first stage.
            part: launch if the sentence has launch, take-off, liftoff or start, also as a noun or in another language (starten, décollage); separation; orbit; entry for re-entry; catch for catch, landing or coming down.
            event: one of dawn, sunrise, morning, noon, afternoon, sunset, dusk, night, midnight. Evening is sunset.
            clock: a time such as 17:30, only if the sentence has one.
            month: 1 to 12, only if a month or a date is named; July is 7. day: of the month, only if named, and never without month.
            wind: if the sentence gives a speed in m/s, that number; else one of none, light, medium, strong, storm. Calm is none.
            from: where the wind comes from: north, north-east, east, south-east, south, south-west, west, north-west. Wind from the sea is east, from the land west.
            gusts: one of none, light, strong; only if gusts are named.
            lost: how many engines fail, are lost, off, dead or broken.
            pilot: network for the neural network or AI; hand for the classic, old or hand-written program; me only if the person says I or myself.
            "Launch at dusk, storm from the south, two engines dead" is {"part":"launch","event":"dusk","wind":"storm","from":"south","lost":2}
            "Can the old program land the spaceship in 8 m/s of wind?" is {"craft":"ship","part":"catch","wind":8,"pilot":"hand"}
            "A night launch on 3 March" is {"part":"launch","event":"night","month":3,"day":3}
            "I fly the first stage" is {"craft":"booster","pilot":"me"}
            If the sentence is about something else, the answer is {}
            The sentence can be in any language.""");

    static Answer ask(ChatModel model, String sentence) {
        String said = model.chat(UserMessage.from(sentence)).aiMessage().text(); // the model has read the form already
        return check(said, LocalDate.now(Studio.HERE));
    }
    // end::wish[]

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> WAYS = List.of("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west");
    private static final Map<String, Float> WIND = Map.of("none", 0f, "light", 3f, "medium", 7f, "strong", 13f, "storm", 20f);
    private static final Map<String, Float> GUSTS = Map.of("none", 0f, "light", 2f, "strong", 7f);

    /** Takes from the form what makes sense. @param today where the tower stands */
    static Answer check(String said, LocalDate today) {
        JsonNode form = JSON.createObjectNode();
        int from = said.indexOf('{');
        int to = said.lastIndexOf('}');
        if (from >= 0 && to > from) {
            try {
                form = JSON.readTree(said.substring(from, to + 1));
            } catch (RuntimeException e) {
                // no form, so nothing was asked for
            }
        }
        var date = today;
        int month = number(form, "month");
        if (month >= 1 && month <= 12) {
            int day = number(form, "day");
            var first = LocalDate.of(today.getYear(), month, 1);
            date = first.withDayOfMonth(day >= 1 && day <= first.lengthOfMonth() ? day : 15);
        }
        Double hour = hour(text(form, "clock"), text(form, "event"), date);
        Float wind = speed(form, "wind", WIND, 25);
        Float gusts = speed(form, "gusts", GUSTS, 12);
        if (gusts == null && wind != null) {
            gusts = Math.min(wind * 0.35f, 7); // a strong wind is never steady
        }
        int way = WAYS.indexOf(text(form, "from").replace(' ', '-'));
        int lost = number(form, "lost");
        String part = text(form, "part");
        boolean ship = text(form, "craft").equals("ship") || part.equals("orbit") || part.equals("entry");
        String go = switch (part) {
            case "launch" -> "launch"; // the Ship begins there too
            case "separation" -> ship ? "orbit" : "staging";
            case "orbit", "entry" -> part;
            case "catch" -> ship ? "dive" : "catch";
            default -> ship ? "dive" : text(form, "craft").equals("booster") ? "catch" : null;
        };
        Mission.Pilots pilot = switch (text(form, "pilot")) {
            case "network" -> Mission.Pilots.NETWORK;
            case "hand" -> Mission.Pilots.HAND;
            default -> null;
        };
        if (text(form, "pilot").equals("me")) {
            go = "yours";
        }
        return new Answer(month >= 1 && month <= 12 ? date.toString() : null, hour, wind, way < 0 ? null : way * 45f, gusts, form.has("lost") && lost >= 0 && lost <= 13 ? lost : null, pilot, go);
    }

    /** Which engines still work when so many are lost: those that the landing needs least go first. */
    static boolean[] works(int lost, boolean ship) {
        var works = new boolean[13];
        Arrays.fill(works, true);
        for (int i = 0; i < Math.min(lost, ship ? 3 : 13); i++) {
            works[(ship ? 2 : 12) - i] = false;
        }
        return works;
    }

    private static Double hour(String clock, String event, LocalDate date) {
        if (clock.matches("\\d{1,2} ?[:.h] ?\\d{2}")) {
            String[] part = clock.split(" ?[:.h] ?");
            double hour = Integer.parseInt(part[0]) + Integer.parseInt(part[1]) / 60.0;
            if (hour < 24 && Integer.parseInt(part[1]) < 60) {
                return hour;
            }
        }
        double rise = sun(date, 3, 12);
        double set = sun(date, 13, 23);
        return switch (event) {
            case "dawn" -> rise - 0.4;
            case "sunrise" -> rise + 0.15;
            case "morning" -> (2 * rise + set) / 3;
            case "noon" -> (rise + set) / 2;
            case "afternoon" -> (rise + 3 * set) / 4;
            case "sunset" -> set - 0.3;
            case "dusk" -> set + 0.4;
            case "night" -> Math.min(set + 2.5, 23.9);
            case "midnight" -> 0.0;
            default -> null;
        };
    }

    /** The hour between these two at which the Sun crosses the horizon. */
    private static double sun(LocalDate date, double from, double to) {
        boolean up = height(date, from) > 0;
        while (to - from > 0.01) {
            double middle = (from + to) / 2;
            if (height(date, middle) > 0 == up) {
                from = middle;
            } else {
                to = middle;
            }
        }
        return from;
    }

    private static double height(LocalDate date, double hour) {
        return Sky.at(Studio.moment(date, hour)).sun().height();
    }

    private static Float speed(JsonNode form, String name, Map<String, Float> words, float most) {
        var node = form.get(name);
        if (node != null && node.isNumber()) {
            return Math.clamp(node.floatValue(), 0, most);
        }
        return words.get(text(form, name));
    }

    private static String text(JsonNode form, String name) {
        var node = form.get(name);
        return node == null || !node.isString() ? "" : node.asString().strip().toLowerCase(Locale.ROOT);
    }

    private static int number(JsonNode form, String name) {
        var node = form.get(name);
        return node == null || !node.isIntegralNumber() || !node.canConvertToInt() ? 0 : node.asInt();
    }

    private Wish() {
    }
}
