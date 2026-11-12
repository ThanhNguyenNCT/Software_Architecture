package vn.edu.hcmut.tmc.attendance.infrastructure;

import java.sql.Timestamp;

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

    @Override
    public boolean record(RecordedEvent recorded) {
        AttendanceEvent e = recorded.event();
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
}
