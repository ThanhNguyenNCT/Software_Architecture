package vn.edu.hcmut.tmc.turnstile.support;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import vn.edu.hcmut.tmc.turnstile.gate.Sleeper;

/**
 * Bean thay thế cho test API: đồng hồ cố định và sink ghi lại. Tên bean khác bean thật ({@code clock}),
 * vì Spring Boot cấm ghi đè bean; {@code @Primary} làm chúng được chọn khi inject.
 */
@TestConfiguration
public class TestBeans {

    public static final Instant T0 = Instant.parse("2026-11-11T01:00:00Z");

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock(T0);
    }

    @Bean
    @Primary
    RecordingSink recordingSink() {
        return new RecordingSink();
    }

    /** Không ngủ thật: chỉ đẩy đồng hồ test, nên {@code latencyMs} đo được đúng bằng độ trễ đã đặt. */
    @Bean
    @Primary
    Sleeper testSleeper(MutableClock c) {
        return c::advance;
    }
}
