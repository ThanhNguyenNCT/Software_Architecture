package vn.edu.hcmut.tmc.attendance.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceLedger;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Use case (core): ghi sự kiện nhận từ RabbitMQ vào sổ chấm công trung tâm. Message trùng (edge gửi lại
 * sau khi mất confirm) chỉ được log, message vẫn được ack.
 */
@Service
@Profile(Profiles.CORE)
public class RecordAttendance {

    private static final Logger log = LoggerFactory.getLogger(RecordAttendance.class);

    private final AttendanceLedger ledger;

    public RecordAttendance(AttendanceLedger ledger) {
        this.ledger = ledger;
    }

    /** @return true nếu ghi mới, false nếu đã có */
    public boolean record(RecordedEvent recorded) {
        boolean inserted = ledger.record(recorded);
        if (!inserted) {
            log.debug("Bỏ qua sự kiện trùng {}", recorded.event().eventId());
        }
        return inserted;
    }
}
