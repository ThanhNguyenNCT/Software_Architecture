package vn.edu.hcmut.tmc.shared.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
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
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.Roles;

/**
 * Chuỗi bảo mật cho web portal (chỉ vai core): session cookie (HttpOnly, SameSite=Lax) và CSRF theo
 * {@code csrf.spa()} của Spring Security. Cookie {@code XSRF-TOKEN} (không HttpOnly) chứa token thô;
 * client gửi nguyên giá trị đó trong header {@code X-XSRF-TOKEN} cho mọi POST/PUT/PATCH/DELETE. Token
 * đổi sau khi đăng nhập nên client phải đọc lại cookie sau login. {@code POST /api/auth/logout} luôn trả
 * 204, kể cả khi chưa đăng nhập (vẫn cần CSRF token).
 *
 * <p>Chuỗi cho {@code /api/kiosk/**} nằm ở module {@code gate} (chỉ X-Kiosk-Key, bỏ qua session cookie,
 * không CSRF) và có {@code @Order} nhỏ hơn. Khi chạy edge mà không có core, {@link #edgeOnlyChain} thay
 * chuỗi session: chỉ mở health/info, chặn mọi thứ khác.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    /** Thứ tự chuỗi kiosk (gate) phải nhỏ hơn số này để chạy trước. */
    public static final int SESSION_CHAIN_ORDER = 100;

    @Bean
    @Order(SESSION_CHAIN_ORDER)
    @Profile(Profiles.CORE)
    SecurityFilterChain sessionChain(HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
            SecurityContextRepository securityContextRepository, CsrfTokenRepository csrfTokenRepository)
            throws Exception {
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
            .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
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

    /**
     * Edge chạy một mình: không có đăng nhập. Mở health/info và tài liệu API, chặn mọi đường dẫn khác
     * ngoài {@code /api/kiosk/**} (chuỗi kiosk chạy trước).
     */
    @Bean
    @Order(SESSION_CHAIN_ORDER)
    @Profile("!" + Profiles.CORE)
    SecurityFilterChain edgeOnlyChain(HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .anyRequest().denyAll())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, e) -> resolver.resolveException(req, res, null, e))
                .accessDeniedHandler((req, res, e) -> resolver.resolveException(req, res, null, e)))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .requestCache(c -> c.disable());
        return http.build();
    }

    /** Controller đăng nhập (identity) lưu SecurityContext vào session qua bean này. */
    @Bean
    @Profile(Profiles.CORE)
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    @Profile(Profiles.CORE)
    CsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    @Bean
    @Profile(Profiles.CORE)
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Xác thực mã NV + mật khẩu; UserDetailsService do module identity cung cấp (vai core). */
    @Bean
    @Profile(Profiles.CORE)
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
}
