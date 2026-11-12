package vn.edu.hcmut.tmc.attendance.infrastructure;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.EventStore;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter edge: {@code INSERT INTO edge.edge_event ... ON CONFLICT (event_id) DO NOTHING RETURNING event_id},
 * nếu có dòng trả về thì ghi tiếp edge.outbox, cả hai trong một giao dịch. Hai request cùng eventId chạy
 * đồng thời: ON CONFLICT làm request sau chờ request trước commit rồi nhận "đã có", không bao giờ lỗi 500.
 */
@Repository
@Profile(Profiles.EDGE)
class JdbcEventStore implements EventStore {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcEventStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    @Transactional
    public boolean appendWithOutbox(RecordedEvent recorded) {
        AttendanceEvent e = recorded.event();
        Optional<UUID> inserted = jdbc.sql("""
                INSERT INTO edge.edge_event (event_id, kiosk_id, gate_id, employee_id, direction, scanned_at, code,
                                             qr_time_step, key_version, nonce, result, deny_reason, recorded_offline)
                VALUES (:eventId, :kioskId, :gateId, :employeeId, :direction, :scannedAt, :code,
                        :timeStep, :keyVersion, :nonce, :result, :denyReason, :offline)
                ON CONFLICT (event_id) DO NOTHING
                RETURNING event_id
                """)
                .param("eventId", e.eventId())
                .param("kioskId", recorded.kioskId())
                .param("gateId", e.gateId())
                .param("employeeId", e.employeeId())
                .param("direction", e.direction().name())
                .param("scannedAt", Timestamp.from(e.scannedAt()))
                .param("code", e.code())
                .param("timeStep", e.qrTimeStep())
                .param("keyVersion", e.keyVersion())
                .param("nonce", e.nonce())
                .param("result", e.result().name())
                .param("denyReason", e.denyReason())
                .param("offline", e.recordedOffline())
                .query(UUID.class)
                .optional();
        if (inserted.isEmpty()) {
            return false;
        }
        jdbc.sql("INSERT INTO edge.outbox (event_id, payload) VALUES (:eventId, CAST(:payload AS jsonb))")
                .param("eventId", e.eventId())
                .param("payload", json.writeValueAsString(recorded))
                .update();
        return true;
    }

    @Override
    public List<PendingOutbox> pendingOutbox(int limit) {
        return jdbc.sql("""
                SELECT id, payload::text AS payload FROM edge.outbox
                WHERE published_at IS NULL ORDER BY id LIMIT :limit
                """)
                .param("limit", limit)
                .query((rs, n) -> new PendingOutbox(rs.getLong("id"),
                        json.readValue(rs.getString("payload"), RecordedEvent.class)))
                .list();
    }

    @Override
    public void markPublished(long outboxId) {
        jdbc.sql("UPDATE edge.outbox SET published_at = now() WHERE id = :id AND published_at IS NULL")
                .param("id", outboxId)
                .update();
    }
}
