package vn.edu.hcmut.tmc.attendance.application;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceLedger;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Use case (core): ghi sự kiện nhận từ RabbitMQ vào sổ chấm công trung tâm, bỏ qua bản trùng. */
@Service
@Profile(Profiles.CORE)
public class RecordAttendance {

    private final AttendanceLedger ledger;

    public RecordAttendance(AttendanceLedger ledger) {
        this.ledger = ledger;
    }

    public void record(AttendanceEvent event) {
        // T44: ledger.record(event); trùng thì chỉ log, vẫn ack message.
        throw new UnsupportedOperationException("T44");
    }
}
