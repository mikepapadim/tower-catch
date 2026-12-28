package demo.tower;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.websockets.next.OnBinaryMessage;
import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.OnTextMessage;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import io.vertx.core.buffer.Buffer;
import jakarta.inject.Inject;
import tools.jackson.databind.ObjectMapper;

/** Wishes in, pictures and news out. The connection comes as a parameter: an injected one does not work on the GPU thread. */
@WebSocket(path = "/flight")
public class TowerSocket {

    private static final Map<String, Screen> SCREENS = new ConcurrentHashMap<>();

    @Inject
    Studio studio;

    @Inject
    ObjectMapper json;

    public record View(Director.Shot shot, double turn, double tilt, double near) {
    }

    public record When(String date, double hour) {
    }

    /** One of these is not null, or none. {@code stick} is x, y and the brake, each from -1 to 1; {@code push} a gust in m/s. */
    public record Said(Mission.Settings settings, When when, View view, float[] push, float[] stick, String go, Double rate) {
    }

    /** A page. It says when it has drawn a picture, so that a slow one is not flooded, and a hidden one gets none. */
    private static final class Screen implements Studio.Page {
        private final WebSocketConnection connection;
        private final ObjectMapper json;
        private final AtomicInteger underWay = new AtomicInteger();

        Screen(WebSocketConnection connection, ObjectMapper json) {
            this.connection = connection;
            this.json = json;
        }

        @Override
        public boolean ready() {
            return underWay.get() < 3;
        }

        @Override
        public void picture(byte[] picture) {
            underWay.incrementAndGet();
            trails(picture);
        }

        @Override
        public void trails(byte[] trails) {
            connection.sendBinary(Buffer.buffer(trails)).subscribe().with(done -> { }, failed -> { });
        }

        @Override
        public void news(Studio.News news) {
            connection.sendText(json.writeValueAsString(news)).subscribe().with(done -> { }, failed -> { });
        }
    }

    @OnOpen
    void open(WebSocketConnection connection) {
        var screen = new Screen(connection, json);
        SCREENS.put(connection.id(), screen);
        studio.watch(screen);
    }

    @OnClose
    void close(WebSocketConnection connection) {
        var screen = SCREENS.remove(connection.id());
        if (screen != null) {
            studio.leave(screen);
        }
    }

    /** A picture was drawn. */
    @OnBinaryMessage
    void drawn(WebSocketConnection connection, Buffer message) {
        var screen = SCREENS.get(connection.id());
        if (screen != null) {
            screen.underWay.updateAndGet(n -> Math.max(n - 1, 0));
        }
    }

    @OnTextMessage
    void hear(String message) {
        var said = json.readValue(message, Said.class);
        var s = said.settings;
        if (s != null && finite(s.wind(), s.from(), s.gusts()) && s.works() != null && s.works().length == 13 && s.pilot() != null) {
            studio.settings(new Mission.Settings(Math.clamp(s.wind(), 0, 25), s.from() % 360, Math.clamp(s.gusts(), 0, 12), s.works(), s.pilot()));
        }
        if (said.when != null && said.when.date != null && said.when.hour >= 0 && said.when.hour <= 24) {
            try {
                var date = LocalDate.parse(said.when.date);
                if (date.getYear() >= 1950 && date.getYear() <= 2050) { // for which the planets are right
                    studio.when(date, said.when.hour);
                }
            } catch (DateTimeException e) {
                // half a date, while someone types
            }
        }
        var v = said.view;
        if (v != null && v.shot != null && finite(v.turn, v.tilt, v.near)) {
            studio.view(v.shot, v.turn % 360, Math.clamp(v.tilt, -90, 90), Math.clamp(v.near, 0.25, 40));
        }
        if (said.push != null && said.push.length == 2 && finite(said.push[0], said.push[1])) {
            double size = Math.max(Math.hypot(said.push[0], said.push[1]) / 45, 1);
            studio.push((float) (said.push[0] / size), (float) (said.push[1] / size));
        }
        if (said.stick != null && said.stick.length == 3 && finite(said.stick[0], said.stick[1], said.stick[2])) {
            studio.stick(Math.clamp(said.stick[0], -1, 1), Math.clamp(said.stick[1], -1, 1), Math.clamp(said.stick[2], -1, 1));
        }
        if (said.go != null) {
            studio.go(said.go);
        }
        if (said.rate != null && finite(said.rate)) {
            studio.rate(said.rate < 0 ? -1 : Math.min(said.rate, 20));
        }
    }

    private static boolean finite(double... numbers) {
        for (double number : numbers) {
            if (!Double.isFinite(number)) {
                return false;
            }
        }
        return true;
    }
}
