package vn.edu.hcmut.tmc.attendance.domain;

/**
 * Port lưu sự kiện ở edge: ghi edge_event và dòng outbox trong CÙNG một giao dịch
 * (transactional outbox, ADR-07). Chống trùng bằng ràng buộc UNIQUE(event_id) của DB.
 */
public interface EventStore {

    /**
     * @param kioskId kiosk đã xác thực (lấy từ API key, không lấy từ body)
     * @return true nếu sự kiện mới được ghi, false nếu {@code eventId} đã có (trùng)
     */
    boolean appendWithOutbox(AttendanceEvent event, String kioskId);
}
