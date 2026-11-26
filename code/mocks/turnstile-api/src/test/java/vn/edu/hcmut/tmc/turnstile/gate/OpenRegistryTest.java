package vn.edu.hcmut.tmc.turnstile.gate;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import vn.edu.hcmut.tmc.turnstile.support.Waits;

class OpenRegistryTest {

    static final OpenCommand CMD = new OpenCommand("BD-G01", UUID.randomUUID(), 100042, "IN");

    static OpenOutcome opened(long ms) {
        return new OpenOutcome.Opened(CMD, new OpenResult(true, ms));
    }

    static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, SECONDS)) {
                throw new IllegalStateException("latch hết hạn");
            }
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void openedIsRememberedAndAttemptNotRepeated() {
        var reg = new OpenRegistry(10);
        var calls = new AtomicInteger();
        var id = UUID.randomUUID();
        var first = reg.openOnce(id, () -> {
            calls.incrementAndGet();
            return opened(120);
        });
        var again = reg.openOnce(id, () -> {
            calls.incrementAndGet();
            return opened(999);
        });
        assertThat(again).isEqualTo(first);
        assertThat(calls).hasValue(1);
    }

    @Test
    void unavailableIsNotRemembered() {
        var reg = new OpenRegistry(10);
        var calls = new AtomicInteger();
        var id = UUID.randomUUID();
        reg.openOnce(id, () -> {
            calls.incrementAndGet();
            return new OpenOutcome.Unavailable(0);
        });
        assertThat(reg.openOnce(id, () -> {
            calls.incrementAndGet();
            return opened(0);
        })).isInstanceOf(OpenOutcome.Opened.class);
        assertThat(calls).hasValue(2);
        assertThat(reg.rememberedCount()).isEqualTo(1);
    }

    @Test
    void concurrentCallsShareOneAttempt() throws Exception {
        var reg = new OpenRegistry(10);
        var calls = new AtomicInteger();
        var id = UUID.randomUUID();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var a = new CompletableFuture<OpenOutcome>();
        var b = new CompletableFuture<OpenOutcome>();
        Thread.ofVirtual().start(() -> a.complete(reg.openOnce(id, () -> {
            calls.incrementAndGet();
            entered.countDown();
            await(release);
            return opened(1500);
        })));
        assertThat(entered.await(2, SECONDS)).isTrue();
        Thread tb = Thread.ofVirtual().start(() -> b.complete(reg.openOnce(id, () -> {
            calls.incrementAndGet();
            return opened(1);
        })));
        // Chờ tới khi B thật sự đứng chờ kết quả của A. Không dùng sleep: sleep có thể để B chưa kịp vào
        // openOnce, và test sẽ xanh giả cả khi single-flight bị gỡ.
        Waits.until(() -> tb.getState() == Thread.State.WAITING, Duration.ofSeconds(2));
        release.countDown();
        assertThat(a.get(5, SECONDS)).isEqualTo(b.get(5, SECONDS));
        assertThat(calls).hasValue(1);
    }

    @Test
    void attemptFailurePropagatesToWaitersAndClearsInFlight() throws Exception {
        var reg = new OpenRegistry(10);
        var id = UUID.randomUUID();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var ownerError = new CompletableFuture<Throwable>();
        var waiterError = new CompletableFuture<Throwable>();
        Thread.ofVirtual().start(() -> {
            try {
                reg.openOnce(id, () -> {
                    entered.countDown();
                    await(release);
                    throw new IllegalStateException("x");
                });
                ownerError.complete(null);
            } catch (Throwable t) {
                ownerError.complete(t);
            }
        });
        assertThat(entered.await(2, SECONDS)).isTrue();
        Thread tw = Thread.ofVirtual().start(() -> {
            try {
                reg.openOnce(id, () -> opened(1));
                waiterError.complete(null);
            } catch (Throwable t) {
                waiterError.complete(t);
            }
        });
        Waits.until(() -> tw.getState() == Thread.State.WAITING, Duration.ofSeconds(2));
        release.countDown();
        assertThat(ownerError.get(5, SECONDS)).isInstanceOf(IllegalStateException.class).hasMessage("x");
        assertThat(waiterError.get(5, SECONDS)).isInstanceOf(IllegalStateException.class).hasMessage("x");
        // In-flight đã được dọn: lần gọi sau chạy attempt mới.
        assertThat(reg.openOnce(id, () -> opened(7))).isEqualTo(opened(7));
        assertThatThrownBy(() -> reg.openOnce(UUID.randomUUID(), () -> {
            throw new IllegalArgumentException("y");
        })).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void interruptedWaiterGetsUnavailableAndKeepsInterruptFlag() throws Exception {
        var reg = new OpenRegistry(10);
        var id = UUID.randomUUID();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Thread.ofVirtual().start(() -> reg.openOnce(id, () -> {
            entered.countDown();
            await(release);
            return opened(1);
        }));
        assertThat(entered.await(2, SECONDS)).isTrue();
        var waiterResult = new CompletableFuture<OpenOutcome>();
        var stillInterrupted = new CompletableFuture<Boolean>();
        Thread tw = Thread.ofVirtual().start(() -> {
            waiterResult.complete(reg.openOnce(id, () -> opened(2)));
            stillInterrupted.complete(Thread.currentThread().isInterrupted());
        });
        Waits.until(() -> tw.getState() == Thread.State.WAITING, Duration.ofSeconds(2));
        tw.interrupt();
        assertThat(waiterResult.get(5, SECONDS)).isInstanceOf(OpenOutcome.Unavailable.class);
        assertThat(stillInterrupted.get(5, SECONDS)).isTrue();
        release.countDown();
    }

    @Test
    void capacityEvictsOldest() {
        var reg = new OpenRegistry(2);
        var calls = new AtomicInteger();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        for (UUID id : List.of(a, b, c)) {
            reg.openOnce(id, () -> {
                calls.incrementAndGet();
                return opened(0);
            });
        }
        assertThat(reg.rememberedCount()).isEqualTo(2);
        reg.openOnce(c, () -> {
            calls.incrementAndGet();
            return opened(0);
        }); // còn nhớ
        reg.openOnce(a, () -> {
            calls.incrementAndGet();
            return opened(0);
        }); // đã bị bỏ
        assertThat(calls).hasValue(4);
    }
}
