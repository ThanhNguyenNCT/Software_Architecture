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
 * edge_event tham chiếu tới); kiosk không còn trong ảnh chụp thì chuyển REVOKED.
 */
@Component
@Profile(Profiles.EDGE)
class GateConfigReplica implements EdgeConfigApplier {

    private final JdbcClient jdbc;

    GateConfigReplica(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void apply(EdgeConfigSnapshot snapshot) {
        for (EdgeConfigSnapshot.KioskEntry kiosk : snapshot.kiosks()) {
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
        List<String> ids = snapshot.kiosks().stream().map(EdgeConfigSnapshot.KioskEntry::id).toList();
        jdbc.sql("UPDATE edge.kiosk SET status = 'REVOKED', synced_at = now() WHERE status <> 'REVOKED'"
                        + " AND NOT (id = ANY(:ids))")
                .param("ids", ids.toArray(String[]::new))
                .update();

        jdbc.sql("DELETE FROM edge.revoked_employee").update();
        for (Long employeeId : snapshot.revokedEmployeeIds()) {
            jdbc.sql("INSERT INTO edge.revoked_employee (employee_id) VALUES (:id)").param("id", employeeId).update();
        }
    }
}
