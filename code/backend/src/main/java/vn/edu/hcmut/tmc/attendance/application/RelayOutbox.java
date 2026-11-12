package vn.edu.hcmut.tmc.attendance.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.attendance.domain.EventPublisher;
import vn.edu.hcmut.tmc.attendance.domain.EventStore;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Use case (edge): đẩy các dòng {@code edge.outbox} chưa publish lên trung tâm, theo thứ tự ghi. Chỉ đánh
 * dấu {@code published_at} sau khi broker confirm. Gặp lỗi đầu tiên thì dừng lượt này (giữ thứ tự, thử lại
 * ở lượt sau). Mất điện giữa lúc publish và lúc đánh dấu thì lượt sau gửi lại: at-least-once, core bỏ trùng
 * theo eventId.
 */
@Service
@Profile(Profiles.EDGE)
public class RelayOutbox {

    private static final Logger log = LoggerFactory.getLogger(RelayOutbox.class);

    private final EventStore store;
    private final EventPublisher publisher;

    public RelayOutbox(EventStore store, EventPublisher publisher) {
        this.store = store;
        this.publisher = publisher;
    }

    /** @return số dòng đã publish trong lượt này */
    public int relay(int batchSize) {
        int published = 0;
        for (EventStore.PendingOutbox row : store.pendingOutbox(batchSize)) {
            try {
                publisher.publish(row.recorded());
            } catch (RuntimeException e) {
                log.warn("Chưa publish được outbox {} (event {}), thử lại lượt sau: {}", row.id(),
                        row.recorded().event().eventId(), e.toString());
                break;
            }
            store.markPublished(row.id());
            published++;
        }
        return published;
    }
}
