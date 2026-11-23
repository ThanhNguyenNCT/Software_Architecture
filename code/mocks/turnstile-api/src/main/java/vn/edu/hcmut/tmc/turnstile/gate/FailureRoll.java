package vn.edu.hcmut.tmc.turnstile.gate;

import java.util.concurrent.ThreadLocalRandom;

/** Quay số xem lần {@code open} này có lỗi không. Được inject để test không phụ thuộc số ngẫu nhiên thật. */
@FunctionalInterface
public interface FailureRoll {

    boolean fails(double failureRate);

    /** Bản thật: tỉ lệ 0 không bao giờ lỗi, tỉ lệ 1 luôn lỗi ({@code nextDouble()} ∈ [0, 1)). */
    static FailureRoll random() {
        return rate -> ThreadLocalRandom.current().nextDouble() < rate;
    }
}
