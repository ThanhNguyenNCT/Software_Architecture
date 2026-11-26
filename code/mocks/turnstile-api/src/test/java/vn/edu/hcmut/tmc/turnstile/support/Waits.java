package vn.edu.hcmut.tmc.turnstile.support;

import static org.assertj.core.api.Assertions.fail;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/** Chờ có hạn cho test bất đồng bộ: hỏi lại mỗi 20 ms, hết hạn thì fail. */
public final class Waits {

    private Waits() {
    }

    public static void until(BooleanSupplier condition, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                fail("điều kiện không thành sau " + timeout.toMillis() + " ms");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("bị ngắt khi đang chờ");
            }
        }
    }
}
