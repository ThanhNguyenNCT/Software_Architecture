package vn.edu.hcmut.tmc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Một codebase, hai vai: profile {@code core} (trung tâm) và {@code edge} (mỗi nhà máy).
 * Demo bật cả hai trong một tiến trình: {@code SPRING_PROFILES_ACTIVE=core,edge}.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class) // tài khoản chỉ ở core.app_user
public class TmcApplication {

    public static void main(String[] args) {
        SpringApplication.run(TmcApplication.class, args);
    }
}
