package vn.edu.hcmut.tmc.turnstile;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Giả lập hệ thống điều khiển cổng xoay của TMC cho demo M2 (T41).
 * Hợp đồng: {@code docs/api/turnstile-mock.yaml}. Trạng thái chỉ nằm trong bộ nhớ.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class TurnstileMockApplication {

    public static void main(String[] args) {
        SpringApplication.run(TurnstileMockApplication.class, args);
    }
}
