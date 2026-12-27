package demo.tower;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Facts for the page and for run.sh, and the code that the page shows. */
@Path("/api")
public class TowerApi {

    public record Server(String version, int java, long startMillis, boolean aotCache) {
    }

    private static final Map<String, String> CODE = Map.of("step", "Flight", "kernel", "Fleet", "futures", "Futures", "think", "Brain", "classic", "Pilot", "rays", "Picture", "tower", "Shapes", "look", "Air",
            "plan", "Eye");
    private static volatile long startMillis;

    @Inject
    Studio studio;

    @ConfigProperty(name = "quarkus.http.port")
    int port;

    void started(@Observes StartupEvent event) {
        startMillis = Start.millis();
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
