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
 * Phía edge: nhận ảnh chụp, bỏ qua nếu version không mới hơn bản đang giữ; ngược lại cho mọi
 * {@link EdgeConfigApplier} ghi bản sao rồi cập nhật edge.config_state, tất cả trong một giao dịch.
 */
@Component
@Profile(Profiles.EDGE)
class EdgeConfigListener {

    private static final Logger log = LoggerFactory.getLogger(EdgeConfigListener.class);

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
        Optional<Long> current = jdbc.sql("SELECT version FROM edge.config_state WHERE id = 1")
                .query(Long.class).optional();
        if (current.isPresent() && current.get() >= snapshot.version()) {
            log.debug("Bỏ qua cấu hình edge v{} (đang giữ v{})", snapshot.version(), current.get());
            return;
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
                INSERT INTO edge.config_state (id, version, issued_at, applied_at) VALUES (1, :v, :issued, now())
                ON CONFLICT (id) DO UPDATE SET version = EXCLUDED.version, issued_at = EXCLUDED.issued_at,
                                               applied_at = EXCLUDED.applied_at
                """)
                .param("v", snapshot.version())
                .param("issued", Timestamp.from(snapshot.issuedAt()))
                .update();
        log.info("Đã áp cấu hình edge v{}", snapshot.version());
    }
}
