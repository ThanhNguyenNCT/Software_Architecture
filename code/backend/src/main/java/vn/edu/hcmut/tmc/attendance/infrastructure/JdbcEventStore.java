package vn.edu.hcmut.tmc.attendance.infrastructure;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.EventStore;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter edge: {@code INSERT INTO edge.edge_event ... ON CONFLICT (event_id) DO NOTHING RETURNING event_id},
 * nếu có dòng trả về thì ghi tiếp edge.outbox, cả hai trong một giao dịch.
 */
@Repository
@Profile(Profiles.EDGE)
class JdbcEventStore implements EventStore {

    private final JdbcClient jdbc;

    JdbcEventStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean appendWithOutbox(AttendanceEvent event, String kioskId) {
        throw new UnsupportedOperationException("T43");
    }
}
