package vn.edu.hcmut.tmc.turnstile.stream;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

import vn.edu.hcmut.tmc.turnstile.TurnstileMockApplication;
import vn.edu.hcmut.tmc.turnstile.support.SseTestClient;
import vn.edu.hcmut.tmc.turnstile.support.Waits;

/**
 * Review Focus 1: graceful shutdown chờ request đang mở, nên một client SSE còn kết nối có thể làm
 * {@code docker compose stop} treo tới 30 s. Broadcaster phải đóng mọi luồng trước khi web server dừng.
 */
class BroadcasterShutdownTest {

    @Test
    void shutdownWithOpenStreamIsFastAndEndsTheStream() {
        var ctx = new SpringApplicationBuilder(TurnstileMockApplication.class).run("--server.port=0");
        int port = Integer.parseInt(ctx.getEnvironment().getProperty("local.server.port"));
        var broadcaster = ctx.getBean(GateEventBroadcaster.class);
        try (var client = SseTestClient.connect(URI.create("http://localhost:" + port + "/gates/stream"))) {
            Waits.until(() -> broadcaster.subscriberCount() == 1, Duration.ofSeconds(2));
            long start = System.nanoTime();
            ctx.close();
            Duration took = Duration.ofNanos(System.nanoTime() - start);
            assertThat(took).isLessThan(Duration.ofSeconds(5));
            assertThat(client.awaitEnd(Duration.ofSeconds(2))).isTrue();
        }
    }
}
