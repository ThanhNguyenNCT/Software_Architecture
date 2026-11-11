package vn.edu.hcmut.tmc.shared.config;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Nạp CsrfToken ngay để cookie {@code XSRF-TOKEN} có trên mọi response {@code /api/**}, kể cả 401
 * của {@code GET /api/me}. Nhờ vậy web portal lấy được token trước khi gọi {@code POST /api/auth/login}.
 * Không đăng ký làm bean (tránh Spring Boot gắn vào mọi request ngoài chuỗi security).
 */
final class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (token != null) {
            token.getToken();
        }
        chain.doFilter(request, response);
    }
}
