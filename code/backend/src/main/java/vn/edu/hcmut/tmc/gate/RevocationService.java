package vn.edu.hcmut.tmc.gate;

import java.time.Clock;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.qr.KeyDirectory;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Danh sách nhân viên và phiên bản khóa bị thu hồi, kiosk tải về để từ chối khi offline. Đọc bản sao ở edge
 * (edge.revoked_employee, edge.public_key qua module qr); {@code version} là phiên bản ảnh chụp cấu hình
 * edge đang giữ (0 khi chưa nhận ảnh chụp nào), tăng mỗi khi core gửi cấu hình mới.
 */
@Service
@Profile(Profiles.EDGE)
class RevocationService {

    private final JdbcClient jdbc;
    private final KeyDirectory keys;
    private final Clock clock;

    RevocationService(JdbcClient jdbc, KeyDirectory keys, Clock clock) {
        this.jdbc = jdbc;
        this.keys = keys;
        this.clock = clock;
    }

    Revocations current() {
        long version = jdbc.sql("SELECT version FROM edge.config_state WHERE id = 1")
                .query(Long.class).optional().orElse(0L);
        var employees = jdbc.sql("SELECT employee_id FROM edge.revoked_employee ORDER BY employee_id")
                .query(Long.class).list();
        return new Revocations(version, clock.instant(), employees, keys.revokedKeyVersions());
    }
}
