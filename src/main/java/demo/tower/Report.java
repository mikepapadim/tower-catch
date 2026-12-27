package demo.tower;

import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;

/** The flight in a few words. The model gets what was measured, and nothing that it says counts if it has a number that was not. */
final class Report {

    // tag::report[]
    static final SystemMessage TASK = SystemMessage.from("""
            You comment on a simulated rocket flight, after it has ended. You get what was measured, one line for each moment.
            Write two or three short sentences in plain English, for someone who has just watched it. Say how it went and what made it hard, if something did.
            Use only these lines. Copy numbers exactly as they are, in digits. Add no other number, no cause and no opinion that is not in them. No heading, no list.""");

    /** @return null if it says a number that is not in the facts */
    static String ask(ChatModel model, List<String> facts) {
        String said = model.chat(UserMessage.from(String.join("\n", facts))).aiMessage().text().strip();
        return honest(said, facts) ? said : null;
    }

    static boolean honest(String said, List<String> facts) {
        var known = new HashSet<String>();
        for (String fact : facts) {
            numbers(fact, known);
        }
        var used = new HashSet<String>();
        numbers(said, used);
        return !said.isEmpty() && known.containsAll(used);
    }
    // end::report[]

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,.:]*");

    private static void numbers(String text, HashSet<String> to) {
        NUMBER.matcher(text).results().forEach(m -> to.add(m.group().replaceAll("[,.:]+$", "").replace(",", "")));
    }

    private Report() {
    }
}
