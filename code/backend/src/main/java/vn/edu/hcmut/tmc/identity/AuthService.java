package vn.edu.hcmut.tmc.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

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

    AuthService(AuthenticationManager authenticationManager, SecurityContextRepository securityContextRepository) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
    }

    void login(LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        // T42: authenticationManager.authenticate(...), đổi session id, securityContextRepository.saveContext(...),
        // rồi đổi CSRF token (CsrfAuthenticationStrategy) vì client đọc lại cookie XSRF-TOKEN sau login.
        throw new UnsupportedOperationException("T42");
    }

    MeResponse me(EmployeeUserDetails principal) {
        throw new UnsupportedOperationException("T42");
    }
}
