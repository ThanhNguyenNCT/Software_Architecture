package vn.edu.hcmut.tmc.turnstile.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Client SSE tối giản cho test: đọc từng dòng của {@code text/event-stream} trên một virtual thread và
 * đẩy vào hàng đợi. Dòng {@link #END} đánh dấu server đã đóng luồng.
 */
public final class SseTestClient implements AutoCloseable {

    /** Một message SSE đã ghép từ các dòng {@code event:} và {@code data:}. */
    public record Event(String name, String data) {
    }

    private static final String END = "\u0000END";

    private final HttpClient http;
    private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
    private final List<String> seen = new ArrayList<>();
    private volatile Stream<String> body;
    private volatile boolean closed;

    private SseTestClient(HttpClient http) {
        this.http = http;
    }

    /** Kết nối và kiểm tra 200 + {@code text/event-stream}. */
    public static SseTestClient connect(URI uri) {
        var http = HttpClient.newBuilder().executor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor())
                .build();
        var client = new SseTestClient(http);
        HttpResponse<Stream<String>> res;
        try {
            res = http.sendAsync(HttpRequest.newBuilder(uri).header("Accept", "text/event-stream").build(),
                    BodyHandlers.ofLines()).get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("không kết nối được SSE " + uri, e);
        }
        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
        client.body = res.body();
        Thread.ofVirtual().start(() -> {
            try {
                client.body.forEach(client.lines::add);
            } catch (RuntimeException e) {
                // luồng bị đóng (client.close() hoặc server tắt): coi như kết thúc
            } finally {
                client.lines.add(END);
            }
        });
        return client;
    }

    /** Message tiếp theo có {@code event:}/{@code data:}; bỏ qua comment và {@code retry:}. */
    public Event nextEvent(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        String name = null;
        StringBuilder data = null;
        while (true) {
            String line = poll(deadline);
            if (line == null) {
                fail("không nhận được sự kiện SSE sau " + timeout.toMillis() + " ms");
            }
            if (line.equals(END)) {
                fail("luồng SSE đã kết thúc");
            }
            if (line.isEmpty()) {
                if (data != null) {
                    return new Event(name == null ? "message" : name, data.toString());
                }
                name = null;
                continue;
            }
            if (line.startsWith("event:")) {
                name = value(line, "event:");
            } else if (line.startsWith("data:")) {
                data = data == null ? new StringBuilder() : data.append('\n');
                data.append(value(line, "data:"));
            }
        }
    }

    /** Có comment {@code : text} (hoặc {@code :text}) trước hạn. */
    public boolean sawComment(String text, Duration timeout) {
        return sawLine(":\\s?" + Pattern.quote(text), timeout);
    }

    /** Có dòng khớp toàn bộ {@code regex} trước hạn (tính cả các dòng đã đọc trước đó). */
    public boolean sawLine(String regex, Duration timeout) {
        var p = Pattern.compile(regex);
        synchronized (seen) {
            if (seen.stream().anyMatch(l -> p.matcher(l).matches())) {
                return true;
            }
        }
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            String line = poll(deadline);
            if (line == null || line.equals(END)) {
                return false;
            }
            if (p.matcher(line).matches()) {
                return true;
            }
        }
    }

    /** Server đóng luồng trước hạn. */
    public boolean awaitEnd(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            String line = poll(deadline);
            if (line == null) {
                return false;
            }
            if (line.equals(END)) {
                return true;
            }
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        var b = body;
        if (b != null) {
            b.close();
        }
        http.shutdownNow();
    }

    private String poll(long deadlineNanos) {
        long left = deadlineNanos - System.nanoTime();
        if (left <= 0) {
            return null;
        }
        try {
            String line = lines.poll(left, TimeUnit.NANOSECONDS);
            if (line != null && !line.equals(END)) {
                synchronized (seen) {
                    seen.add(line);
                }
            }
            if (line != null && line.equals(END)) {
                lines.add(END); // giữ dấu kết thúc cho lần đọc sau
            }
            return line;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private static String value(String line, String prefix) {
        String v = line.substring(prefix.length());
        return v.startsWith(" ") ? v.substring(1) : v;
    }
}
