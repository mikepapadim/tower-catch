package demo.tower;

import java.nio.file.Path;
import java.util.List;

import com.qxotic.jinfer.langchain4j.JinferChatModel;
import dev.langchain4j.data.message.UserMessage;

/** By hand: what the language model says about ten flights, and what of it would be shown. */
final class Comments {

    public static void main(String[] args) {
        System.setProperty("jinfer.threads", "8");
        var model = JinferChatModel.builder().modelPath(Path.of(System.getProperty("user.home"), ".cache/tower-catch/Qwen3.5-4B-Q4_K_M.gguf")).contextCapacity(2048).temperature(0.0).maxOutputTokens(150).thinking(false).build()
                .withCachedPrompt(List.of(Report.TASK), List.of());
        int shown = 0;
        for (int i = 0; i < 10; i++) {
            boolean ship = i % 2 == 1;
            var settings = new Mission.Settings(new float[] {5, 5, 13, 11, 20, 18, 25, 22, 3, 9}[i], 110, new float[] {1.5f, 1.5f, 6, 5, 9, 8, 12, 11, 0, 3}[i], Wish.works(new int[] {0, 0, 3, 1, 5, 1, 7, 2, 0, 0}[i], ship),
                    i < 8 ? Mission.Pilots.NETWORK : Mission.Pilots.HAND);
            var mission = new Mission(Brain.load(ship ? "/ship.bin" : "/booster.bin"), settings, 40 + i, ship);
            while (mission.end() == 0) {
                mission.go(0.2);
            }
            var news = new Studio.News(ship, "", 0, 0, 0, 0, 0, "", 0, 0, null, mission.end(), mission.result(), "", mission.events(), settings, "", "", "", 0, 0, "", 0, 0, null);
            var facts = Report.facts(news);
            String said = model.chat(UserMessage.from(String.join("\n", facts.stream().map(Report.Fact::text).toList()))).aiMessage().text().strip();
            boolean good = Report.honest(said, facts, mission.end() == Flight.CAUGHT);
            shown += good ? 1 : 0;
            System.out.printf("%s [%s]%n    %s%n", good ? "shown  " : "dropped", mission.result(), said.replace("\n", " "));
        }
        System.out.printf("%d of 10 shown%n", shown);
        System.exit(0);
    }
}
