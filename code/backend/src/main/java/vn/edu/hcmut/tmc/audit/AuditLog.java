package vn.edu.hcmut.tmc.audit;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Audit log chỉ ghi thêm (ADR-09): bảng core.audit_log không có UPDATE/DELETE trong code.
 * {@code detailJson} là chuỗi JSON (lưu jsonb), không chứa mật khẩu hay API key.
 */
@Service
public class AuditLog {

    private final JdbcClient jdbc;

    AuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Ghi cùng giao dịch với thao tác được audit, để không có thao tác nào thiếu dấu vết. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String actor, String action, String target, String detailJson) {
        jdbc.sql("""
                INSERT INTO core.audit_log (actor, action, target, detail)
                VALUES (:actor, :action, :target, CAST(:detail AS jsonb))
                """)
                .param("actor", actor)
                .param("action", action)
                .param("target", target)
                .param("detail", detailJson == null ? "{}" : detailJson)
                .update();
    }
}
