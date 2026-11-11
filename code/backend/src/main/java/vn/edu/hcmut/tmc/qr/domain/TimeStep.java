package vn.edu.hcmut.tmc.qr.domain;

import java.time.Instant;

/** Bước thời gian 30 giây của QR động: {@code floor(unixSeconds / 30)}. */
public final class TimeStep {

    public static final long SECONDS = 30;
    /** Dung sai lệch đồng hồ cho phép khi xác minh: |timeStep - now| <= 1. */
    public static final long TOLERANCE = 1;

    private TimeStep() {
    }

    public static long of(Instant instant) {
        return Math.floorDiv(instant.getEpochSecond(), SECONDS);
    }

    public static Instant end(long timeStep) {
        return Instant.ofEpochSecond((timeStep + 1) * SECONDS);
    }
}
