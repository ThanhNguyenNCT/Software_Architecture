package vn.edu.hcmut.tmc.attendance.application;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.EventStore;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Use case (edge): nhận lô tối đa {@value #MAX_BATCH} sự kiện từ kiosk, idempotent theo eventId. */
@Service
@Profile(Profiles.EDGE)
public class IngestEventBatch {

    public static final int MAX_BATCH = 100;

    private final EventStore eventStore;

    public IngestEventBatch(EventStore eventStore) {
        this.eventStore = eventStore;
    }

    public IngestResult ingest(List<AttendanceEvent> events, String kioskId) {
        // T43: với mỗi event, eventStore.appendWithOutbox(...) -> accepted hoặc duplicates;
        // event sai (ví dụ gateId khác gate của kiosk) -> rejected, type = ProblemTypes.uri(slug).toString().
        throw new UnsupportedOperationException("T43");
    }
}
