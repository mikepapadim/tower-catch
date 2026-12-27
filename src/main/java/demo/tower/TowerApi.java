package demo.tower;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Facts for the page and for run.sh, and the code that the page shows. */
@Path("/api")
public class TowerApi {

    public record Server(String version, int java, long startMillis, boolean aotCache) {
    }

    private static final Map<String, String> CODE = Map.ofEntries(
            Map.entry("step", "Flight"), Map.entry("kernel", "Fleet"), Map.entry("futures", "Futures"), Map.entry("think", "Brain"),
            Map.entry("classic", "Pilot"), Map.entry("rays", "Picture"), Map.entry("tower", "Shapes"), Map.entry("look", "Air"),
            Map.entry("plan", "Eye"), Map.entry("plasma", "Picture"), Map.entry("wish", "Wish"), Map.entry("report", "Report"));
    private static volatile long startMillis;

    public record Sentence(String text) {
    }

    /** @param answer null if the language model is not there */
    public record Heard(Wish.Answer answer, boolean[] works, double seconds) {
    }

    public record Told(String text) {
    }

    @Inject
    Studio studio;

    @Inject
    Language language;

    @ConfigProperty(name = "quarkus.http.port")
    int port;

    void started(@Observes StartupEvent event) {
        startMillis = Start.millis();
        language.wake();
        Logger.getLogger("Quarkus").infof("Quarkus started in %d ms, open http://localhost:%d", startMillis, port);
    }

    @GET
    @Path("/server")
    public Server server() {
        String version = Quarkus.class.getPackage().getImplementationVersion();
        return new Server(version == null ? "" : version, Runtime.version().feature(), startMillis, Start.AOT_CACHE);
    }

    @GET
    @Path("/status")
    public Studio.Status status() {
        return studio.status();
    }

    @POST
    @Path("/wish")
    public Heard wish(Sentence sentence) throws InterruptedException {
        if (sentence == null || sentence.text == null || sentence.text.isBlank() || sentence.text.length() > 200) {
            throw new BadRequestException();
        }
        long start = System.nanoTime();
        var answer = language.hear(sentence.text.strip());
        boolean ship = answer != null && (answer.go() == null ? studio.last() != null && studio.last().ship() : List.of("orbit", "entry", "dive").contains(answer.go()));
        return new Heard(answer, answer == null || answer.lost() == null ? null : Wish.works(answer.lost(), ship), (System.nanoTime() - start) / 1e9);
    }

    /** What the language model says about the flight that has just ended. Empty if there is none, or if it said what was not measured. */
    @GET
    @Path("/report")
    public Told report() throws InterruptedException {
        var flight = studio.last();
        String said = flight == null || flight.end() == 0 ? null : language.tell(facts(flight));
        return new Told(said == null ? "" : said);
    }

    private static List<String> facts(Studio.News flight) {
        var s = flight.settings();
        var facts = new ArrayList<String>();
        facts.add("Stage: " + (flight.ship() ? "the Ship" : "the booster"));
        facts.add("Pilot: " + switch (s.pilot()) {
            case NETWORK -> "the neural network";
            case HAND -> "the classic program, written by hand";
            case YOU -> "the visitor";
        });
        facts.add(String.format(Locale.ROOT, "Wind: %.0f m/s, gusts of %.0f m/s", s.wind(), s.gusts()));
        flight.events().stream().skip(Math.max(flight.events().size() - 7, 0)).forEach(e -> facts.add(e.what()));
        if (!flight.rival().isEmpty()) {
            facts.add("The neural network from the same place: " + flight.rival());
        }
        return facts;
    }

    @GET
    @Path("/language")
    public Language.State language() {
        return language.state();
    }

    /** Downloads the language model, because someone asked for it. */
    @POST
    @Path("/language")
    public void fetch() {
        language.fetch();
    }

    /** The part of a source between its two tags. */
    @GET
    @Path("/code/{part}")
    public String code(@PathParam("part") String part) {
        String file = CODE.get(part);
        if (file == null) {
            throw new NotFoundException();
        }
        try (var in = TowerApi.class.getResourceAsStream("/code/" + file + ".java")) {
            String all = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String open = "// tag::" + part + "[]\n";
            int from = all.indexOf(open) + open.length();
            return all.substring(from, all.indexOf("// end::" + part + "[]", from)).stripIndent().stripTrailing();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
