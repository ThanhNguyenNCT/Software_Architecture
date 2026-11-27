package vn.edu.hcmut.tmc.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.shared.problem.ProblemException;
import vn.edu.hcmut.tmc.shared.problem.ProblemTypes;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Đăng nhập bằng mã NV + mật khẩu, lưu SecurityContext vào session (cookie HttpOnly, SameSite=Lax).
 * Đăng xuất do Spring Security xử lý ở {@code POST /api/auth/logout} (xem SecurityConfig).
 */
@Service
@Profile(Profiles.CORE)
class AuthService {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;

    AuthService(AuthenticationManager authenticationManager, SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    void login(LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.employeeCode(), request.password()));
        if (authentication.getPrincipal() instanceof EmployeeUserDetails employee && employee.isRevoked()) {
            throw new ProblemException(ProblemTypes.EMPLOYEE_REVOKED, "Nhân viên đã bị thu hồi quyền.");
        }
        if (!(authentication.getPrincipal() instanceof EmployeeUserDetails)) {
            throw new IllegalStateException("Authentication trả về principal không phải nhân viên.");
        }

        if (httpRequest.getSession(false) != null) {
            httpRequest.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        new CsrfAuthenticationStrategy(csrfTokenRepository).onAuthentication(authentication, httpRequest, httpResponse);
        CsrfToken newToken = csrfTokenRepository.generateToken(httpRequest);
        csrfTokenRepository.saveToken(newToken, httpRequest, httpResponse);
    }

    MeResponse me(EmployeeUserDetails principal) {
        return new MeResponse(principal.employeeId(), principal.employeeCode(), principal.fullName(), principal.roles());
    }
}
