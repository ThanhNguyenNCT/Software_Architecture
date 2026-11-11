package vn.edu.hcmut.tmc.attendance.infrastructure;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceLedger;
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
    public boolean record(AttendanceEvent event) {
        throw new UnsupportedOperationException("T44");
    }
}
