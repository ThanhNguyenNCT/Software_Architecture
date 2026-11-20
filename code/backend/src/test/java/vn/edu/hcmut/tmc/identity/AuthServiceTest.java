package vn.edu.hcmut.tmc.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;

import vn.edu.hcmut.tmc.shared.problem.ProblemException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    AuthenticationManager authenticationManager;

    @Mock
    SecurityContextRepository securityContextRepository;

    @Mock
    CsrfTokenRepository csrfTokenRepository;

    @Mock
    HttpServletRequest request;

    @Mock
    HttpServletResponse response;

    @Mock
    CsrfToken csrfToken;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void loginPersistsSessionAndRotatesCsrfToken() {
        EmployeeUserDetails employee = employee(false);
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                employee, null, employee.getAuthorities());
        when(authenticationManager.authenticate(any())).thenReturn(authentication);
        when(csrfTokenRepository.generateToken(request)).thenReturn(csrfToken);

        new AuthService(authenticationManager, securityContextRepository, csrfTokenRepository)
                .login(new LoginRequest("E001", "password"), request, response);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(authentication);
        verify(securityContextRepository).saveContext(any(), same(request), same(response));
        verify(csrfTokenRepository).saveToken(csrfToken, request, response);
    }

    @Test
    void revokedEmployeeCannotEstablishSession() {
        EmployeeUserDetails employee = employee(true);
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                employee, null, employee.getAuthorities());
        when(authenticationManager.authenticate(any())).thenReturn(authentication);

        assertThatThrownBy(() -> new AuthService(authenticationManager, securityContextRepository, csrfTokenRepository)
                .login(new LoginRequest("E900", "password"), request, response))
                .isInstanceOf(ProblemException.class)
                .extracting(ex -> ((ProblemException) ex).slug())
                .isEqualTo("employee-revoked");
        verify(securityContextRepository, never()).saveContext(any(), any(), any());
    }

    @Test
    void meReturnsCurrentPrincipalFields() {
        EmployeeUserDetails employee = employee(false);

        MeResponse response = new AuthService(authenticationManager, securityContextRepository, csrfTokenRepository)
                .me(employee);

        assertThat(response).isEqualTo(new MeResponse(100001, "E001", "Nguyễn Văn An", List.of("EMPLOYEE")));
    }

    private static EmployeeUserDetails employee(boolean revoked) {
        return new EmployeeUserDetails(100001, "E001", "Nguyễn Văn An", List.of("EMPLOYEE"), true, revoked, null);
    }
}
