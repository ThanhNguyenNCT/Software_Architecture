package vn.edu.hcmut.tmc.attendance.infrastructure;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceLedger;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Adapter core: {@code INSERT INTO core.attendance_event ... ON CONFLICT (event_id) DO NOTHING}. */
@Repository
@Profile(Profiles.CORE)
class JdbcAttendanceLedger implements AttendanceLedger {

    private final JdbcClient jdbc;

    JdbcAttendanceLedger(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Khóa theo mã (advisory lock, nhả khi giao dịch kết thúc) trước khi ghi: hai consumer ghi đồng thời hai
     * sự kiện cùng mã sẽ chạy lần lượt, nên {@link #otherGrantedUses} của giao dịch sau luôn thấy dòng của
     * giao dịch trước. Gọi trong giao dịch của RecordAttendance.
     */
    @Override
    public boolean record(RecordedEvent recorded) {
        AttendanceEvent e = recorded.event();
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", e.employeeId() + ":" + e.qrTimeStep() + ":" + e.nonce())
                .query((rs, n) -> 1)
                .list();
        return jdbc.sql("""
                INSERT INTO core.attendance_event (event_id, gate_id, kiosk_id, employee_id, direction, scanned_at,
                                                   code, qr_time_step, key_version, nonce, result, deny_reason,
                                                   recorded_offline)
                VALUES (:eventId, :gateId, :kioskId, :employeeId, :direction, :scannedAt,
                        :code, :timeStep, :keyVersion, :nonce, :result, :denyReason, :offline)
                ON CONFLICT (event_id) DO NOTHING
                """)
                .param("eventId", e.eventId())
                .param("gateId", e.gateId())
                .param("kioskId", recorded.kioskId())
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
                .update() == 1;
    }

    @Override
    public List<CodeUse> otherGrantedUses(AttendanceEvent event) {
        return jdbc.sql("""
                SELECT event_id, kiosk_id, gate_id FROM core.attendance_event
                WHERE employee_id = :employeeId AND qr_time_step = :timeStep AND nonce = :nonce
                  AND result = 'GRANTED' AND event_id <> :eventId
                ORDER BY received_at
                """)
                .param("employeeId", event.employeeId())
                .param("timeStep", event.qrTimeStep())
                .param("nonce", event.nonce())
                .param("eventId", event.eventId())
                .query((rs, n) -> new CodeUse(rs.getObject("event_id", UUID.class), rs.getString("kiosk_id"),
                        rs.getString("gate_id")))
                .list();
    }
}
