package vn.edu.hcmut.tmc.identity;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.shared.Profiles;

/** Nạp tài khoản theo mã NV từ core.app_user + core.user_role. Chỉ được gọi khi đăng nhập (vai core). */
@Service
@Profile(Profiles.CORE)
class EmployeeUserDetailsService implements UserDetailsService {

    private final JdbcClient jdbc;

    EmployeeUserDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public EmployeeUserDetails loadUserByUsername(String employeeCode) {
        record Row(long id, String code, String name, String hash, boolean enabled, boolean revoked) {
        }
        Row row = jdbc.sql("""
                SELECT e.id, e.employee_code, e.full_name, u.password_hash, u.enabled,
                       (e.status = 'REVOKED') AS revoked
                FROM core.employee e JOIN core.app_user u ON u.employee_id = e.id
                WHERE e.employee_code = :code
                """)
                .param("code", employeeCode)
                .query((rs, n) -> new Row(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getBoolean(5) || rs.getBoolean(6), rs.getBoolean(6)))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Không có tài khoản"));
        List<String> roles = jdbc.sql("SELECT role FROM core.user_role WHERE employee_id = :id ORDER BY role")
                .param("id", row.id())
                .query(String.class)
                .list();
        return new EmployeeUserDetails(row.id(), row.code(), row.name(), roles, row.enabled(), row.revoked(),
                row.hash());
    }
}
