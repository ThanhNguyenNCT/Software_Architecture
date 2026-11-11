package vn.edu.hcmut.tmc.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import vn.edu.hcmut.tmc.shared.Profiles;

/** {@code POST /api/auth/login} và {@code GET /api/me}. Logout: xem SecurityConfig. */
@RestController
@Profile(Profiles.CORE)
class AuthController {

    private final AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/api/auth/login")
    ResponseEntity<Void> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        authService.login(request, httpRequest, httpResponse);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/me")
    MeResponse me(@AuthenticationPrincipal EmployeeUserDetails principal) {
        return authService.me(principal);
    }
}
