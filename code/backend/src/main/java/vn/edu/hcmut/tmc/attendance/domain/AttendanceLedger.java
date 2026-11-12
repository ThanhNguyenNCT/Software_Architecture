package vn.edu.hcmut.tmc.attendance.domain;

import java.util.List;
import java.util.UUID;

/**
 * Port ghi sổ chấm công ở trung tâm (core.attendance_event):
 * {@code INSERT ... ON CONFLICT (event_id) DO NOTHING}.
 */
public interface AttendanceLedger {

    /** @return true nếu ghi mới, false nếu đã có (message bị gửi lại). */
    boolean record(RecordedEvent recorded);

    /**
     * Các sự kiện GRANTED KHÁC (khác eventId) dùng cùng một mã, tức cùng (employeeId, qrTimeStep, nonce).
     * Có kết quả nghĩa là một mã đã mở cổng hai lần, thường do kiosk offline nên edge không chặn được.
     */
    List<CodeUse> otherGrantedUses(AttendanceEvent event);

    /** Một lần dùng mã đã ghi trong sổ. */
    record CodeUse(UUID eventId, String kioskId, String gateId) {
    }
}
