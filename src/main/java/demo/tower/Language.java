package demo.tower;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.DoubleConsumer;
import java.util.function.Function;

import org.jboss.logging.Logger;

import com.qxotic.jinfer.langchain4j.JinferChatModel;

import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;

/** The language model: finds its file, or downloads it once when someone asks for that, and has one thread that uses it. */
@ApplicationScoped
public class Language {

    private static final Logger LOG = Logger.getLogger("Language");
    private static final String NAME = "Qwen3.5-4B-Q4_K_M.gguf";
    private static final URI FROM = URI.create("https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/e87f176479d0855a907a41277aca2f8ee7a09523/" + NAME);
    private static final long SIZE = 2_740_937_888L;
    private static final String SHA256 = "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4";
    private static final Path HOME = Path.of(System.getProperty("user.home"), ".cache");
    private static final Path OWN = HOME.resolve("tower-catch").resolve(NAME);

    /** @param there whether the file is on this disk, @param part of the download that is done, or -1 if there is none */
    public record State(boolean there, double part, String problem) {
    }

    private record Models(ChatModel wish, ChatModel report) {
    }

    private final ExecutorService thread = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("language").daemon().factory());
    private final AtomicBoolean awake = new AtomicBoolean();
    private final AtomicBoolean loading = new AtomicBoolean();
    private volatile double part = -1;
    private volatile String problem = "";
    private Models models; // only its thread touches it

    /** The file, here or where two other demos keep the same one; null if there is none. */
    private static Path file() {
        for (Path file : List.of(OWN, HOME.resolve("any-city").resolve(NAME), HOME.resolve("darkroom").resolve(NAME))) {
            if (file.toFile().length() == SIZE) {
                return file;
            }
        }
        return null;
    }

    State state() {
        return new State(file() != null, part, problem);
    }

    /** What the sentence asks for, or null if the model is not there. */
    Wish.Answer hear(String sentence) throws InterruptedException {
        return ask(models -> Wish.ask(models.wish, sentence));
    }

    /** The flight in a few words, or null if there is no model, or if it says something that was not measured. */
    String tell(List<Report.Fact> facts, boolean caught) throws InterruptedException {
        return ask(models -> Report.ask(models.report, facts, caught));
    }

    private <T> T ask(Function<Models, T> what) throws InterruptedException {
        Path file = file();
        if (file == null) {
            return null;
        }
        long start = System.nanoTime();
        Callable<T> work = () -> what.apply(models(file));
        try {
            T answer = thread.submit(work).get();
            LOG.infof("answered in %.1f s on the CPU", (System.nanoTime() - start) / 1e9);
            return answer;
        } catch (ExecutionException e) {
            LOG.error("the language model does not work", e.getCause());
            problem = "The language model did not work; the log says why.";
            return null;
        }
    }

    private Models models(Path file) {
        if (models == null) {
            long start = System.nanoTime();
            // more threads than fast cores make it slower, and leave nothing for others
            System.getProperties().putIfAbsent("jinfer.threads", "" + Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 8));
            var model = JinferChatModel.builder().modelPath(file).contextCapacity(2048).temperature(0.0).maxOutputTokens(150).thinking(false).build();
            models = new Models(model.withCachedPrompt(List.of(Wish.FORM), List.of()), model.withCachedPrompt(List.of(Report.TASK), List.of()));
            LOG.infof("the language model is ready after %.1f s", (System.nanoTime() - start) / 1e9);
        }
        return models;
    }

    /** Gets the model ready while the visitor still types. */
    void wake() {
        Path file = file();
        if (file != null && !awake.getAndSet(true)) {
            thread.execute(() -> {
                try {
                    models(file);
                } catch (RuntimeException | Error e) {
                    LOG.debug("the first sentence will tell", e);
                }
            });
        }
    }

    /** Begins the download, if there is a need. */
    void fetch() {
        if (file() != null || !loading.compareAndSet(false, true)) {
            return;
        }
        problem = "";
        part = 0;
        Thread.ofVirtual().start(() -> {
            try {
                Files.createDirectories(OWN.getParent());
                Path some = OWN.resolveSibling(NAME + ".part");
                long have = length(some);
                long free = Files.getFileStore(OWN.getParent()).getUsableSpace();
                if (free < SIZE - have + 1_000_000_000L) {
                    throw new IOException(String.format(Locale.ROOT, "it needs %.1f GB more, and only %.1f GB are free", (SIZE - have) / 1e9, free / 1e9));
                }
                fetch(FROM, some, SIZE, now -> part = now, 2000, 60_000);
                if (!SHA256.equals(sha256(some))) {
                    Files.delete(some);
                    throw new IOException("the download is damaged, start it again");
                }
                Files.move(some, OWN, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | InterruptedException e) {
                LOG.warn("no language model", e);
                problem = "The language model could not be downloaded: " + e.getMessage();
            } finally {
                part = -1;
                loading.set(false);
            }
        });
    }

    /**
     * Downloads the rest of a file. When the connection breaks, or nothing arrives for a while, it goes on where it was; it gives up after eight tries
     * in a row that brought nothing.
     *
     * @param pause   milliseconds before the second try; later ones wait longer, up to 15 times this
     * @param silence milliseconds without data after which the connection counts as broken
     */
    private static void fetch(URI from, Path part, long size, DoubleConsumer progress, long pause, long silence) throws IOException, InterruptedException {
        int failed = 0;
        for (long have = length(part); have < size; have = length(part)) {
            try {
                rest(from, part, have, size, progress, silence);
            } catch (Refused e) {
                throw e;
            } catch (IOException e) {
                failed = length(part) > have ? 1 : failed + 1;
                if (failed >= 8) {
                    throw e;
                }
                Thread.sleep(pause * Math.min(15, 1L << failed - 1));
            }
        }
    }

    /** The server answered, and another try would not help. */
    private static final class Refused extends IOException {

        Refused(String message) {
            super(message);
        }
    }

    private static long length(Path part) throws IOException {
        return Files.exists(part) ? Files.size(part) : 0;
    }

    private static void rest(URI from, Path part, long have, long size, DoubleConsumer progress, long silence) throws IOException, InterruptedException {
        var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofMillis(silence)).build();
        var last = new AtomicLong(System.nanoTime());
        // closing the client ends a read that waits for ever
        Thread guard = Thread.ofVirtual().start(() -> {
            try {
                while (System.nanoTime() - last.get() < silence * 1_000_000) {
                    Thread.sleep(Math.max(1, silence / 10));
                }
                client.shutdownNow();
            } catch (InterruptedException e) {
                // the download has ended
            }
        });
        try {
            var request = HttpRequest.newBuilder(from).header("Range", "bytes=" + have + "-").header("User-Agent", "tower-catch/1.0").build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status >= 500 || status == 429) {
                throw new IOException("the server answers HTTP " + status);
            } else if (status != 206 && status != 200) {
                throw new Refused("the server answers HTTP " + status);
            }
            have = status == 206 ? have : 0;
            try (InputStream in = response.body();
                    var out = Files.newOutputStream(part, StandardOpenOption.CREATE, have > 0 ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                var buffer = new byte[1 << 16];
                for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                    last.set(System.nanoTime());
                    out.write(buffer, 0, n);
                    have += n;
                    progress.accept((double) have / size);
                }
            }
        } finally {
            guard.interrupt();
            client.shutdownNow();
        }
    }

    private static String sha256(Path file) throws IOException {
        try (var in = Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance("SHA-256");
            var buffer = new byte[1 << 16];
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
