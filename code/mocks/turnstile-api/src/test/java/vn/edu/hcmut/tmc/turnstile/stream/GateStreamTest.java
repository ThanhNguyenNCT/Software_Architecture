package vn.edu.hcmut.tmc.turnstile.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.json.JsonMapper;
import vn.edu.hcmut.tmc.turnstile.support.SseTestClient;
import vn.edu.hcmut.tmc.turnstile.support.Waits;

@SpringBootTest(webEnvironment = RANDOM_PORT, properties = "turnstile.sse-ping-interval=200ms")
class GateStreamTest {

    @LocalServerPort
    int port;
    @Autowired
    GateEventSink sink;
    @Autowired
    GateEventBroadcaster broadcaster;

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final UUID ID = UUID.fromString("0b8f3c2e-6a1d-4e7b-9f10-2c5d8a7e4b31");
    static final Instant AT = Instant.parse("2026-11-11T01:00:07.640Z");

    URI stream() {
        return URI.create("http://localhost:" + port + "/gates/stream");
    }

    @Test
    void sendsRetryAndConnectedFirst() {
        try (var c = SseTestClient.connect(stream())) {
            assertThat(c.sawLine("retry: ?3000", Duration.ofSeconds(2))).isTrue();
            assertThat(c.sawComment("connected", Duration.ofSeconds(2))).isTrue();
        }
    }

    @Test
    void gateOpenedHasExactContractShape() {
        try (var c = SseTestClient.connect(stream())) {
            Waits.until(() -> broadcaster.subscriberCount() == 1, Duration.ofSeconds(2));
            sink.publish(new GateOpened("BD-G01", ID, 100042, "IN", 120, AT));
            var e = c.nextEvent(Duration.ofSeconds(2));
            assertThat(e.name()).isEqualTo("gate-opened");
            assertThat(e.data()).doesNotContain("\n");
            assertThat(JSON.readTree(e.data()).propertyNames())
                    .containsExactlyInAnyOrder("gateId", "eventId", "employeeId", "direction", "latencyMs", "at");
            assertThat(JSON.readTree(e.data()).get("at").stringValue()).isEqualTo("2026-11-11T01:00:07.640Z");
        }
    }

    @Test
    void nullableFieldsAreWrittenAsNull() {
        try (var c = SseTestClient.connect(stream())) {
            Waits.until(() -> broadcaster.subscriberCount() == 1, Duration.ofSeconds(2));
            sink.publish(new GateRejected("BD-G01", null, "qr-malformed", AT));
            sink.publish(new KioskHeartbeat("BD-K01", false, 12, null, AT));
            sink.publish(new GateUnavailable("BD-G01", ID, 1500, AT));
            var r = JSON.readTree(c.nextEvent(Duration.ofSeconds(2)).data());
            assertThat(r.has("eventId")).isTrue();
            assertThat(r.get("eventId").isNull()).isTrue();
            var h = c.nextEvent(Duration.ofSeconds(2));
            assertThat(h.name()).isEqualTo("kiosk-heartbeat");
            assertThat(JSON.readTree(h.data()).get("lastSyncAt").isNull()).isTrue();
            var u = c.nextEvent(Duration.ofSeconds(2));
            assertThat(u.name()).isEqualTo("gate-unavailable");
            assertThat(JSON.readTree(u.data()).propertyNames())
                    .containsExactlyInAnyOrder("gateId", "eventId", "latencyMs", "at");
        }
    }

    @Test
    void pingsPeriodically() {
        try (var c = SseTestClient.connect(stream())) {
            assertThat(c.sawComment("ping", Duration.ofSeconds(2))).isTrue();
        }
    }

    @Test
    void notAcceptableWithoutEventStream() throws Exception {
        var res = HttpClient.newHttpClient().send(HttpRequest.newBuilder(stream())
                .header("Accept", "application/json").build(), BodyHandlers.discarding());
        assertThat(res.statusCode()).isEqualTo(406);
    }

    @Test
    void closedClientIsDroppedAndOthersStillReceive() { // Review Focus 2
        try (var alive = SseTestClient.connect(stream())) {
            var gone = SseTestClient.connect(stream());
            Waits.until(() -> broadcaster.subscriberCount() == 2, Duration.ofSeconds(2));
            gone.close();
            assertThatCode(() -> sink.publish(new GateOpened("BD-G01", ID, 1, "IN", 0, AT)))
                    .doesNotThrowAnyException();
            assertThat(alive.nextEvent(Duration.ofSeconds(2)).name()).isEqualTo("gate-opened");
            Waits.until(() -> {
                sink.publish(new GateOpened("BD-G01", ID, 1, "IN", 0, AT));
                return broadcaster.subscriberCount() == 1;
            }, Duration.ofSeconds(3));
        }
    }

    @Test
    void concurrentPublishesDoNotInterleave() throws Exception {
        try (var c = SseTestClient.connect(stream());
             var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Waits.until(() -> broadcaster.subscriberCount() == 1, Duration.ofSeconds(2));
            for (int t = 0; t < 8; t++) {
                pool.submit(() -> {
                    for (int i = 0; i < 50; i++) {
                        sink.publish(new GateOpened("BD-G01", UUID.randomUUID(), 1, "IN", 0, AT));
                    }
                });
            }
            for (int i = 0; i < 400; i++) {
                var e = c.nextEvent(Duration.ofSeconds(5));
                assertThat(e.name()).isEqualTo("gate-opened");
                assertThat(JSON.readTree(e.data()).get("gateId").stringValue()).isEqualTo("BD-G01");
            }
        }
    }
}
