package vn.edu.hcmut.tmc.shared.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import vn.edu.hcmut.tmc.shared.Roles;

/**
 * Chuỗi bảo mật cho web portal: session cookie (HttpOnly, SameSite=Lax) và CSRF dạng cookie
 * (cookie {@code XSRF-TOKEN}, header {@code X-XSRF-TOKEN}). Chuỗi cho {@code /api/kiosk/**}
 * nằm ở module {@code gate} (X-Kiosk-Key, không CSRF) và có {@code @Order} nhỏ hơn.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    /** Thứ tự chuỗi kiosk (gate) phải nhỏ hơn số này để chạy trước. */
    public static final int SESSION_CHAIN_ORDER = 100;

    @Bean
    @Order(SESSION_CHAIN_ORDER)
    SecurityFilterChain sessionChain(HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
            SecurityContextRepository securityContextRepository) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/api/qr/**").hasRole(Roles.EMPLOYEE)
                .requestMatchers("/api/admin/**").hasRole(Roles.ADMIN)
                // Chỉ tới đây khi profile edge tắt (không có chuỗi kiosk).
                .requestMatchers("/api/kiosk/**").denyAll()
                .anyRequest().authenticated())
            .csrf(csrf -> csrf.spa())
            .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
            .securityContext(ctx -> ctx.securityContextRepository(securityContextRepository))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, e) -> resolver.resolveException(req, res, null, e))
                .accessDeniedHandler((req, res, e) -> resolver.resolveException(req, res, null, e)))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .requestCache(c -> c.disable());
        return http.build();
    }

    /** Controller đăng nhập (identity) lưu SecurityContext vào session qua bean này. */
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Xác thực mã NV + mật khẩu; UserDetailsService do module identity cung cấp. */
    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
}
