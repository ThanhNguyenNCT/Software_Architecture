package vn.edu.hcmut.tmc.attendance.domain;

import java.util.Objects;

/**
 * Sự kiện edge đã nhận, kèm kiosk đã xác thực (lấy từ X-Kiosk-Key, không lấy từ body). Đây là nội dung
 * dòng {@code edge.outbox} và message gửi lên core qua exchange {@code tmc.attendance}.
 */
public record RecordedEvent(AttendanceEvent event, String kioskId) {

    public RecordedEvent {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(kioskId, "kioskId");
    }
}
