package vn.edu.hcmut.tmc.attendance.domain;

/**
 * Port ghi sổ chấm công ở trung tâm (core.attendance_event):
 * {@code INSERT ... ON CONFLICT (event_id) DO NOTHING}.
 */
public interface AttendanceLedger {

    /** @return true nếu ghi mới, false nếu đã có (message bị gửi lại). */
    boolean record(RecordedEvent recorded);
}
