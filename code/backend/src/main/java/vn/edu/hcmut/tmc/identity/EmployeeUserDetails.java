package vn.edu.hcmut.tmc.identity;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Principal của phiên đăng nhập. Module khác lấy {@code employeeId} qua
 * {@code @AuthenticationPrincipal EmployeeUserDetails} (API công khai của identity).
 */
public final class EmployeeUserDetails implements UserDetails, CredentialsContainer {

    private final long employeeId;
    private final String employeeCode;
    private final String fullName;
    private final List<String> roles;
    private final boolean enabled;
    private final boolean revoked;
    private String passwordHash;

    public EmployeeUserDetails(long employeeId, String employeeCode, String fullName, List<String> roles,
            boolean enabled, boolean revoked, String passwordHash) {
        this.employeeId = employeeId;
        this.employeeCode = employeeCode;
        this.fullName = fullName;
        this.roles = List.copyOf(roles);
        this.enabled = enabled;
        this.revoked = revoked;
        this.passwordHash = passwordHash;
    }

    public long employeeId() {
        return employeeId;
    }

    public String employeeCode() {
        return employeeCode;
    }

    public String fullName() {
        return fullName;
    }

    public List<String> roles() {
        return roles;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return employeeCode;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    public boolean isRevoked() {
        return revoked;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
