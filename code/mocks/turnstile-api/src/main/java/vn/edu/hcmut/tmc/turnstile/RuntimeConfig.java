package vn.edu.hcmut.tmc.turnstile;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import vn.edu.hcmut.tmc.turnstile.config.MockProperties;
import vn.edu.hcmut.tmc.turnstile.gate.OpenRegistry;

/** Các bean hạ tầng được inject để test thay bằng bản cố định (giờ, chờ, quay số lỗi). */
@Configuration
public class RuntimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    OpenRegistry openRegistry(MockProperties p) {
        return new OpenRegistry(p.idempotencyCapacity());
    }
}
