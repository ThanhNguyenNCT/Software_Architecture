package vn.edu.hcmut.tmc.turnstile.gate;

import java.time.Duration;

/** Cách chờ độ trễ của cổng. Bản thật ngủ trên luồng (virtual thread); test thay bằng đẩy đồng hồ. */
@FunctionalInterface
public interface Sleeper {

    void sleep(Duration d) throws InterruptedException;

    static Sleeper real() {
        return Thread::sleep;
    }
}
