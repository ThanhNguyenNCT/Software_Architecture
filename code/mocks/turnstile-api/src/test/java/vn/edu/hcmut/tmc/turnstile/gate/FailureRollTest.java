package vn.edu.hcmut.tmc.turnstile.gate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** Bản thật: tỉ lệ 0 không bao giờ lỗi, tỉ lệ 1 luôn lỗi. */
class FailureRollTest {

    @Test
    void rateZeroNeverFails() {
        var roll = FailureRoll.random();
        assertThat(IntStream.range(0, 10_000).noneMatch(i -> roll.fails(0))).isTrue();
    }

    @Test
    void rateOneAlwaysFails() {
        var roll = FailureRoll.random();
        assertThat(IntStream.range(0, 10_000).allMatch(i -> roll.fails(1))).isTrue();
    }
}
