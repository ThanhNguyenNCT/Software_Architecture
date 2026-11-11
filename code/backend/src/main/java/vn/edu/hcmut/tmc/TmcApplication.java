package vn.edu.hcmut.tmc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Một codebase, hai vai: profile {@code core} (trung tâm) và {@code edge} (mỗi nhà máy).
 * Demo bật cả hai trong một tiến trình: {@code SPRING_PROFILES_ACTIVE=core,edge}.
 */
@SpringBootApplication
public class TmcApplication {

    public static void main(String[] args) {
        SpringApplication.run(TmcApplication.class, args);
    }
}
