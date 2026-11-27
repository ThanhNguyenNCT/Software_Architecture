package vn.edu.hcmut.tmc.turnstile.gate;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import vn.edu.hcmut.tmc.turnstile.config.GateConfig;
import vn.edu.hcmut.tmc.turnstile.config.GateConfigStore;
import vn.edu.hcmut.tmc.turnstile.config.MockProperties;
import vn.edu.hcmut.tmc.turnstile.shared.GateUnavailableException;
import vn.edu.hcmut.tmc.turnstile.stream.GateOpened;
import vn.edu.hcmut.tmc.turnstile.stream.GateRejected;
import vn.edu.hcmut.tmc.turnstile.stream.GateUnavailable;
import vn.edu.hcmut.tmc.turnstile.support.MutableClock;
import vn.edu.hcmut.tmc.turnstile.support.RecordingSink;
import vn.edu.hcmut.tmc.turnstile.support.Waits;

/** Unit test, không có Spring: đồng hồ và việc chờ đều giả, quay số lỗi dùng bản thật với tỉ lệ 0 và 1. */
class GateServiceTest {

    static final Instant T0 = Instant.parse("2026-11-11T01:00:00Z");
    static final MockProperties PROPS =
            new MockProperties(120, 0, Duration.ofSeconds(3), Duration.ofSeconds(15), 10000);

    MutableClock clock;
    RecordingSink sink;
    GateConfigStore store;
    UUID ID;

    static OpenCommand cmd(UUID id) {
        return new OpenCommand("BD-G01", id, 100042, "IN");
    }

    GateService service(Sleeper sleeper) {
        return new GateService(store, new OpenRegistry(100), new GateStates(), sink, FailureRoll.random(), sleeper,
                clock, PROPS);
    }

    GateService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(T0);
        sink = new RecordingSink();
        store = new GateConfigStore(PROPS);
        ID = UUID.randomUUID();
        service = service(clock::advance);
    }

    @Test
    void openWaitsConfiguredLatencyAndPublishesOnce() {
        var r = service.open(cmd(ID));
        assertThat(r).isEqualTo(new OpenResult(true, 120));
        assertThat(sink.events()).singleElement().isEqualTo(
                new GateOpened("BD-G01", ID, 100042, "IN", 120, T0.plusMillis(120)));
    }

    @Test
    void replayDoesNotWaitOrPublishAgain() {
        service.open(cmd(ID));
        var after = clock.instant();
        assertThat(service.open(cmd(ID))).isEqualTo(new OpenResult(true, 120));
        assertThat(clock.instant()).isEqualTo(after);
        assertThat(sink.events()).hasSize(1);
    }

    @Test
    void replayWithDifferentBodyReturnsRememberedResult() {
        service.open(cmd(ID));
        var other = new OpenCommand("BD-G01", ID, 999, "OUT");
        assertThat(service.open(other)).isEqualTo(new OpenResult(true, 120));
        assertThat(sink.events()).hasSize(1);
    }

    @Test
    void alwaysFailingGateThrowsPublishesAndForgets() {
        store.replace(new GateConfig(0, 1));
        assertThatThrownBy(() -> service.open(cmd(ID))).isInstanceOf(GateUnavailableException.class)
                .hasMessage("Cổng BD-G01 không phản hồi sau 0 ms.");
        assertThat(sink.events()).singleElement().isInstanceOf(GateUnavailable.class);
        store.replace(new GateConfig(0, 0));
        assertThat(service.open(cmd(ID)).opened()).isTrue();
    }

    @Test
    void statusOpenForThreeSecondsThenClosed() {
        service.open(cmd(ID));
        assertThat(service.status("BD-G01").state()).isEqualTo("OPEN");
        clock.advance(Duration.ofMillis(2999));
        assertThat(service.status("BD-G01").state()).isEqualTo("OPEN");
        clock.advance(Duration.ofMillis(1));
        assertThat(service.status("BD-G01").state()).isEqualTo("CLOSED");
    }

    @Test
    void unknownGateIsClosedWithNullLastEvent() {
        assertThat(service.status("BD-G99")).isEqualTo(new GateStatus("BD-G99", "CLOSED", null));
    }

    @Test
    void offlineWhenFailureRateIsOne() {
        service.open(cmd(ID));
        store.replace(new GateConfig(0, 1));
        assertThat(service.status("BD-G01").state()).isEqualTo("OFFLINE");
    }

    @Test
    void rejectUpdatesLastEventButStaysClosed() {
        service.reject("BD-G01", null, "qr-expired");
        assertThat(service.status("BD-G01")).isEqualTo(new GateStatus("BD-G01", "CLOSED", T0));
        assertThat(sink.events()).singleElement().isEqualTo(new GateRejected("BD-G01", null, "qr-expired", T0));
    }

    @Test
    void interruptedWhileWaitingIsUnavailable() {
        var s = service(d -> {
            throw new InterruptedException();
        });
        assertThatThrownBy(() -> s.open(cmd(ID))).isInstanceOf(GateUnavailableException.class);
        assertThat(Thread.interrupted()).isTrue(); // cờ interrupt được giữ (và xóa ở đây)
        assertThat(sink.events()).isEmpty();
    }

    @Test
    void inFlightOpenKeepsConfigSnapshot() throws Exception {
        store.replace(new GateConfig(500, 0));
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var s = service(blockingSleeper(entered, release));
        var result = new CompletableFuture<OpenResult>();
        Thread.ofVirtual().start(() -> result.complete(s.open(cmd(ID))));
        assertThat(entered.await(2, SECONDS)).isTrue();
        store.replace(new GateConfig(0, 1));
        release.countDown();
        assertThat(result.get(5, SECONDS)).isEqualTo(new OpenResult(true, 500));
    }

    @Test
    void kioskRetryDuringSlowOpenOpensGateOnce() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var s = service(blockingSleeper(entered, release));
        var first = new CompletableFuture<OpenResult>();
        var retry = new CompletableFuture<OpenResult>();
        Thread.ofVirtual().start(() -> first.complete(s.open(cmd(ID))));
        assertThat(entered.await(2, SECONDS)).isTrue();
        Thread t2 = Thread.ofVirtual().start(() -> retry.complete(s.open(cmd(ID))));
        Waits.until(() -> t2.getState() == Thread.State.WAITING, Duration.ofSeconds(2));
        release.countDown();
        assertThat(first.get(5, SECONDS)).isEqualTo(retry.get(5, SECONDS));
        assertThat(sink.events()).filteredOn(e -> e instanceof GateOpened).hasSize(1);
    }

    /** Sleeper đẩy đồng hồ rồi chặn tới khi test thả latch. */
    Sleeper blockingSleeper(CountDownLatch entered, CountDownLatch release) {
        return d -> {
            clock.advance(d);
            entered.countDown();
            if (!release.await(5, SECONDS)) {
                throw new IllegalStateException("latch hết hạn");
            }
        };
    }
}
