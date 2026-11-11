package vn.edu.hcmut.tmc.shared.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Một nguồn thời gian duy nhất (UTC) để test thay được bằng {@code Clock.fixed}. */
@Configuration(proxyBeanMethods = false)
class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
