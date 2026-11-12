package vn.edu.hcmut.tmc.attendance.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.attendance.application.RelayOutbox;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter lịch (edge): chạy {@link RelayOutbox} mỗi {@code tmc.edge.outbox.relay-interval}. fixedDelay nên
 * hai lượt không chạy chồng nhau; còn dòng chờ thì chạy tiếp ngay tới khi hết hoặc gặp lỗi.
 */
@Component
@Profile(Profiles.EDGE)
class OutboxRelayJob {

    private final RelayOutbox relayOutbox;
    private final int batchSize;

    OutboxRelayJob(RelayOutbox relayOutbox, @Value("${tmc.edge.outbox.batch-size:100}") int batchSize) {
        this.relayOutbox = relayOutbox;
        this.batchSize = batchSize;
    }

    @Scheduled(initialDelayString = "${tmc.edge.outbox.relay-interval:2s}",
            fixedDelayString = "${tmc.edge.outbox.relay-interval:2s}")
    void run() {
        while (relayOutbox.relay(batchSize) == batchSize) {
            // còn đủ một lô nữa: chạy tiếp, dừng khi lô thiếu (đã hết) hoặc gặp lỗi
        }
    }
}
