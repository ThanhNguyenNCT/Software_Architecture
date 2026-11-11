package vn.edu.hcmut.tmc.gate;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import vn.edu.hcmut.tmc.shared.Roles;
import vn.edu.hcmut.tmc.shared.problem.ProblemException;
import vn.edu.hcmut.tmc.shared.problem.ProblemTypes;
import vn.edu.hcmut.tmc.shared.security.KioskPrincipal;

/**
 * Xác thực kiosk bằng header {@value #HEADER}: băm SHA-256, tra edge.kiosk. Không có/sai key ->
 * 401 kiosk-unauthenticated; kiosk đã thu hồi -> 403 kiosk-revoked. Chỉ gắn vào chuỗi
 * {@code /api/kiosk/**} (KioskSecurityConfig), không phải bean để Boot không gắn cho mọi request.
 */
final class KioskApiKeyFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Kiosk-Key";

    private final KioskRepository kiosks;
    private final HandlerExceptionResolver resolver;

    KioskApiKeyFilter(KioskRepository kiosks, HandlerExceptionResolver resolver) {
        this.kiosks = kiosks;
        this.resolver = resolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String apiKey = request.getHeader(HEADER);
        Optional<KioskRepository.KioskRow> kiosk = (apiKey == null || apiKey.isBlank())
                ? Optional.empty()
                : kiosks.findByApiKeyHash(ApiKeyHasher.sha256Hex(apiKey));
        if (kiosk.isEmpty()) {
            reject(request, response, ProblemTypes.KIOSK_UNAUTHENTICATED, "Thiếu hoặc sai " + HEADER + ".");
            return;
        }
        if (kiosk.get().revoked()) {
            reject(request, response, ProblemTypes.KIOSK_REVOKED, "Kiosk " + kiosk.get().id() + " đã bị thu hồi.");
            return;
        }
        KioskPrincipal principal = new KioskPrincipal(kiosk.get().id(), kiosk.get().gateId());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + Roles.KIOSK)));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, String slug, String detail) {
        resolver.resolveException(request, response, null, new ProblemException(slug, detail));
    }
}
