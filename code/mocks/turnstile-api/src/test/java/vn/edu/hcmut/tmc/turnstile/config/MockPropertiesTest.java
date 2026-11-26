package vn.edu.hcmut.tmc.turnstile.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.context.ConfigurableApplicationContext;

import vn.edu.hcmut.tmc.turnstile.TurnstileMockApplication;

/** Cấu hình lúc khởi động: mặc định đúng spec mục 10, giá trị sai thì app không chạy. */
class MockPropertiesTest {

    @Test
    void defaultsMatchSpec() {
        try (var ctx = run()) {
            var p = ctx.getBean(MockProperties.class);
            assertThat(p.defaultLatencyMs()).isEqualTo(120);
            assertThat(p.defaultFailureRate()).isZero();
            assertThat(p.openDuration()).isEqualTo(Duration.ofSeconds(3));
            assertThat(p.ssePingInterval()).isEqualTo(Duration.ofSeconds(15));
            assertThat(p.idempotencyCapacity()).isEqualTo(10_000);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"turnstile.default-latency-ms=10001", "turnstile.default-latency-ms=-1",
            "turnstile.default-failure-rate=1.5", "turnstile.idempotency-capacity=0"})
    void invalidStartupConfigStopsTheApp(String bad) {
        assertThatThrownBy(() -> run(bad).close()).hasRootCauseInstanceOf(BindValidationException.class);
    }

    /**
     * Truyền giá trị bằng tham số dòng lệnh: {@code SpringApplicationBuilder.properties(...)} chỉ đặt
     * "default properties", bị {@code application.yml} ghi đè.
     */
    static ConfigurableApplicationContext run(String... props) {
        var args = java.util.stream.Stream.concat(java.util.stream.Stream.of("server.port=0"),
                java.util.Arrays.stream(props)).map(p -> "--" + p).toArray(String[]::new);
        return new SpringApplicationBuilder(TurnstileMockApplication.class).run(args);
    }
}
