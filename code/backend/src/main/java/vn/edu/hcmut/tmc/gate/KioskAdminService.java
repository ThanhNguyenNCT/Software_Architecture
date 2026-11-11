package vn.edu.hcmut.tmc.gate;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.edu.hcmut.tmc.audit.AuditLog;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigChanged;
import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.problem.ResourceNotFoundException;

/**
 * Thu hồi kiosk (T49 "kiosk bị thu hồi"): đặt core.kiosk.status = REVOKED và ghi audit log trong cùng
 * giao dịch, rồi báo {@link EdgeConfigChanged} để edge nhận ảnh chụp mới sau khi commit.
 * Gọi lại với kiosk đã thu hồi vẫn thành công; kiosk không tồn tại -> 404 (ResourceNotFoundException).
 */
@Service
@Profile(Profiles.CORE)
class KioskAdminService {

    private final JdbcClient jdbc;
    private final AuditLog auditLog;
    private final ApplicationEventPublisher events;

    KioskAdminService(JdbcClient jdbc, AuditLog auditLog, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.auditLog = auditLog;
        this.events = events;
    }

    @Transactional
    void revoke(String kioskId, String actorEmployeeCode) {
        int found = jdbc.sql("""
                UPDATE core.kiosk SET status = 'REVOKED', revoked_at = coalesce(revoked_at, now())
                WHERE id = :id
                """)
                .param("id", kioskId)
                .update();
        if (found == 0) {
            throw new ResourceNotFoundException("Không có kiosk " + kioskId + ".");
        }
        auditLog.record(actorEmployeeCode, "KIOSK_REVOKE", kioskId, null);
        events.publishEvent(new EdgeConfigChanged("thu hồi kiosk " + kioskId));
    }
}
