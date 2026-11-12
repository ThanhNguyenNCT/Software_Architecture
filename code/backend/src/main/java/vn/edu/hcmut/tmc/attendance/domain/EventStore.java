package vn.edu.hcmut.tmc.attendance.domain;

import java.util.List;

/**
 * Port lưu sự kiện ở edge: ghi edge_event và dòng outbox trong CÙNG một giao dịch
 * (transactional outbox, ADR-07). Chống trùng bằng ràng buộc UNIQUE(event_id) của DB.
 */
public interface EventStore {

    /**
     * @return true nếu sự kiện mới được ghi, false nếu {@code eventId} đã có (trùng)
     */
    boolean appendWithOutbox(RecordedEvent recorded);

    /** Tối đa {@code limit} dòng outbox chưa publish, theo thứ tự ghi. */
    List<PendingOutbox> pendingOutbox(int limit);

    /** Đánh dấu đã publish (broker đã confirm). */
    void markPublished(long outboxId);

    /** Một dòng {@code edge.outbox} chưa publish. */
    record PendingOutbox(long id, RecordedEvent recorded) {
    }
}
