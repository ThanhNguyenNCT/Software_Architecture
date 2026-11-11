package vn.edu.hcmut.tmc.edgesync;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Phía edge: nhận ảnh chụp và áp nếu (1) edge chưa có bản nào, (2) {@code epoch} khác bản đang giữ
 * (database core được tạo lại, version chạy lại từ đầu), hoặc (3) cùng epoch và {@code version} lớn hơn.
 * Còn lại thì bỏ qua. Áp = cho mọi {@link EdgeConfigApplier} ghi bản sao rồi cập nhật edge.config_state,
 * tất cả trong một giao dịch.
 */
@Component
@Profile(Profiles.EDGE)
class EdgeConfigListener {

    private static final Logger log = LoggerFactory.getLogger(EdgeConfigListener.class);

    private record State(String epoch, long version) {
    }

    private final List<EdgeConfigApplier> appliers;
    private final JdbcClient jdbc;

    EdgeConfigListener(List<EdgeConfigApplier> appliers, JdbcClient jdbc) {
        this.appliers = appliers;
        this.jdbc = jdbc;
    }

    @RabbitListener(queues = "#{edgeConfigQueue.name}")
    @Transactional
    public void onSnapshot(EdgeConfigSnapshot snapshot) {
        // Khóa bảng để hai lần áp đồng thời (nhiều consumer) không chen nhau.
        jdbc.sql("LOCK TABLE edge.config_state IN EXCLUSIVE MODE").update();
        Optional<State> current = jdbc.sql("SELECT epoch::text, version FROM edge.config_state WHERE id = 1")
                .query((rs, n) -> new State(rs.getString(1), rs.getLong(2)))
                .optional();
        boolean epochChanged = current.isPresent() && !current.get().epoch().equals(snapshot.epoch());
        if (current.isPresent() && !epochChanged && current.get().version() >= snapshot.version()) {
            log.debug("Bỏ qua cấu hình edge v{} (đang giữ v{})", snapshot.version(), current.get().version());
            return;
        }
        if (epochChanged) {
            // WARN: bình thường chỉ xảy ra khi tạo lại database core. Lặp lại liên tục nghĩa là có hai core
            // cùng gửi lên một broker và edge đang bị lật cấu hình qua lại.
            log.warn("Epoch cấu hình edge đổi {} -> {}: áp v{} dù đang giữ v{}", current.get().epoch(),
                    snapshot.epoch(), snapshot.version(), current.get().version());
        }
        try {
            appliers.forEach(a -> a.apply(snapshot));
        } catch (RuntimeException e) {
            // Queue cấu hình không có dead-letter: bản này bị bỏ, lần gửi sau thử lại. Phải log mức ERROR
            // để không âm thầm giữ cấu hình cũ.
            log.error("Không áp được cấu hình edge v{}; edge vẫn giữ bản cũ", snapshot.version(), e);
            throw e;
        }
        jdbc.sql("""
                INSERT INTO edge.config_state (id, epoch, version, issued_at, applied_at)
                VALUES (1, CAST(:epoch AS uuid), :v, :issued, now())
                ON CONFLICT (id) DO UPDATE SET epoch = EXCLUDED.epoch, version = EXCLUDED.version,
                                               issued_at = EXCLUDED.issued_at, applied_at = EXCLUDED.applied_at
                """)
                .param("epoch", snapshot.epoch())
                .param("v", snapshot.version())
                .param("issued", Timestamp.from(snapshot.issuedAt()))
                .update();
        log.info("Đã áp cấu hình edge v{}", snapshot.version());
    }
}
