package vn.edu.hcmut.tmc.gate;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigApplier;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Phía edge: ghi bản sao kiosk và nhân viên bị thu hồi. Kiosk chỉ upsert, không xóa (scan_claim và
 * edge_event tham chiếu tới).
 *
 * <p>Thứ tự: (1) kiosk không còn trong ảnh chụp chuyển REVOKED; (2) với mỗi kiosk trong ảnh chụp, dòng
 * khác id đang giữ cùng api_key_hash (kiosk được tạo lại với id mới, cùng key) bị đổi hash thành
 * {@code 'revoked:' || id} và REVOKED để UNIQUE(api_key_hash) không chặn; (3) upsert theo id.
 * Hash tombstone không bao giờ khớp SHA-256 hex nên key đó chỉ còn xác thực cho kiosk mới.
 */
@Component
@Profile(Profiles.EDGE)
class GateConfigReplica implements EdgeConfigApplier {

    static final String TOMBSTONE_PREFIX = "revoked:";

    private final JdbcClient jdbc;

    GateConfigReplica(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void apply(EdgeConfigSnapshot snapshot) {
        List<String> ids = snapshot.kiosks().stream().map(EdgeConfigSnapshot.KioskEntry::id).toList();
        jdbc.sql("UPDATE edge.kiosk SET status = 'REVOKED', synced_at = now() WHERE status <> 'REVOKED'"
                        + " AND NOT (id = ANY(:ids))")
                .param("ids", ids.toArray(String[]::new))
                .update();

        for (EdgeConfigSnapshot.KioskEntry kiosk : snapshot.kiosks()) {
            jdbc.sql("""
                    UPDATE edge.kiosk SET api_key_hash = :prefix || id, status = 'REVOKED', synced_at = now()
                    WHERE api_key_hash = :hash AND id <> :id
                    """)
                    .param("prefix", TOMBSTONE_PREFIX)
                    .param("hash", kiosk.apiKeyHash())
                    .param("id", kiosk.id())
                    .update();
            jdbc.sql("""
                    INSERT INTO edge.kiosk (id, gate_id, api_key_hash, status, synced_at)
                    VALUES (:id, :gate, :hash, :status, now())
                    ON CONFLICT (id) DO UPDATE SET gate_id = EXCLUDED.gate_id, api_key_hash = EXCLUDED.api_key_hash,
                                                   status = EXCLUDED.status, synced_at = EXCLUDED.synced_at
                    """)
                    .param("id", kiosk.id())
                    .param("gate", kiosk.gateId())
                    .param("hash", kiosk.apiKeyHash())
                    .param("status", kiosk.status())
                    .update();
        }

        jdbc.sql("DELETE FROM edge.revoked_employee").update();
        for (Long employeeId : snapshot.revokedEmployeeIds()) {
            jdbc.sql("INSERT INTO edge.revoked_employee (employee_id) VALUES (:id)").param("id", employeeId).update();
        }
    }
}
