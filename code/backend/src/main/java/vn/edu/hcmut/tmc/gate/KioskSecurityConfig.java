package vn.edu.hcmut.tmc.gate;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.Roles;
import vn.edu.hcmut.tmc.shared.config.SecurityConfig;

/**
 * Chuỗi bảo mật Device API ({@code /api/kiosk/**}, vai edge): xác thực CHỈ bằng X-Kiosk-Key. Session
 * cookie bị bỏ qua (SecurityContext không đọc từ session), không CSRF (header không bị trình duyệt tự
 * gửi nên không có rủi ro CSRF).
 */
@Configuration(proxyBeanMethods = false)
@Profile(Profiles.EDGE)
class KioskSecurityConfig {

    @Bean
    @Order(SecurityConfig.SESSION_CHAIN_ORDER - 10)
    SecurityFilterChain kioskChain(HttpSecurity http, KioskRepository kiosks,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        http
            .securityMatcher("/api/kiosk/**")
            .authorizeHttpRequests(auth -> auth.anyRequest().hasRole(Roles.KIOSK))
            .addFilterBefore(new KioskApiKeyFilter(kiosks, resolver), AuthorizationFilter.class)
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .securityContext(ctx -> ctx.securityContextRepository(new RequestAttributeSecurityContextRepository()))
            .requestCache(c -> c.disable())
            .anonymous(a -> a.disable())
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, e) -> resolver.resolveException(req, res, null, e))
                .accessDeniedHandler((req, res, e) -> resolver.resolveException(req, res, null, e)));
        return http.build();
    }
}
