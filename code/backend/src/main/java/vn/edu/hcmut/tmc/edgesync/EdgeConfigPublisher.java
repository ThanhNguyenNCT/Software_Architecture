package vn.edu.hcmut.tmc.edgesync;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Phía core: gom ảnh chụp từ mọi {@link EdgeConfigContributor} và publish. Gửi khi khởi động, khi có
 * {@link EdgeConfigChanged} (sau commit), và định kỳ để edge mới tham gia hay lỡ message vẫn bắt kịp.
 */
@Component
@Profile(Profiles.CORE)
public class EdgeConfigPublisher {

    private static final Logger log = LoggerFactory.getLogger(EdgeConfigPublisher.class);

    /** Chờ broker confirm tối đa chừng này; quá hạn chỉ log WARN, không chặn luồng gửi. */
    static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);

    private final List<EdgeConfigContributor> contributors;
    private final RabbitTemplate rabbit;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final TransactionTemplate readSnapshot;

    EdgeConfigPublisher(List<EdgeConfigContributor> contributors, RabbitTemplate rabbit, JdbcClient jdbc,
            Clock clock, PlatformTransactionManager transactionManager) {
        this.contributors = contributors;
        this.rabbit = rabbit;
        this.jdbc = jdbc;
        this.clock = clock;
        this.readSnapshot = new TransactionTemplate(transactionManager);
        this.readSnapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        // Luôn là giao dịch riêng: nếu được gọi bên trong một giao dịch khác (ví dụ
        // fallbackExecution của onChanged), REPEATABLE READ và thứ tự nextval vẫn đúng như mô tả dưới.
        this.readSnapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Gom và gửi ngay một ảnh chụp mới; trả về ảnh chụp đã gửi.
     *
     * <p>{@code synchronized} + lấy version trước khi đọc, trong một giao dịch REPEATABLE READ riêng
     * (REQUIRES_NEW): ảnh chụp có version lớn hơn luôn đọc dữ liệu không cũ hơn, và các phần (key, kiosk,
     * nhân viên) nhất quán với nhau. Không có thì lần gửi định kỳ đọc dữ liệu cũ có thể lấy version lớn
     * hơn lần gửi sau khi thu hồi, và edge sẽ giữ bản cũ.
     *
     * <p>Broker confirm được theo dõi bất đồng bộ: nack hoặc không confirm trong {@link #CONFIRM_TIMEOUT}
     * thì log WARN; lần gửi định kỳ sau sẽ bù.
     */
    public synchronized EdgeConfigSnapshot publishNow() {
        EdgeConfigSnapshot snapshot = readSnapshot.execute(status -> {
            long version = jdbc.sql("SELECT nextval('core.edge_config_version')").query(Long.class).single();
            String epoch = jdbc.sql("SELECT epoch::text FROM core.edge_config_epoch WHERE id = 1")
                    .query(String.class).single();
            var builder = new EdgeConfigSnapshot.Builder();
            contributors.forEach(c -> c.contribute(builder));
            return builder.build(epoch, version, clock.instant());
        });
        CorrelationData correlation = new CorrelationData("edge-config-v" + snapshot.version());
        rabbit.convertAndSend(EdgeSyncMessaging.EXCHANGE, "", snapshot, correlation);
        watchConfirm(correlation, snapshot.version());
        log.info("Gửi cấu hình edge v{}: {} key, {} kiosk, {} nhân viên bị thu hồi", snapshot.version(),
                snapshot.keys().size(), snapshot.kiosks().size(), snapshot.revokedEmployeeIds().size());
        return snapshot;
    }

    private static void watchConfirm(CorrelationData correlation, long version) {
        correlation.getFuture()
                .orTimeout(CONFIRM_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                .whenComplete((confirm, error) -> {
                    if (error instanceof TimeoutException) {
                        log.warn("Broker chưa confirm cấu hình edge v{} sau {} giây", version,
                                CONFIRM_TIMEOUT.toSeconds());
                    } else if (error != null) {
                        log.warn("Không nhận được confirm cho cấu hình edge v{}: {}", version, error.toString());
                    } else if (!confirm.ack()) {
                        log.warn("Broker từ chối (nack) cấu hình edge v{}: {}", version, confirm.reason());
                    }
                });
    }

    @EventListener(ApplicationReadyEvent.class)
    void onStartup() {
        publishSafely("khởi động");
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onChanged(EdgeConfigChanged event) {
        publishSafely(event.reason());
    }

    @Scheduled(initialDelayString = "${tmc.edge-config.republish-interval:60s}",
            fixedDelayString = "${tmc.edge-config.republish-interval:60s}")
    void republish() {
        publishSafely("định kỳ");
    }

    /** Mất RabbitMQ không được làm hỏng thao tác của admin; lần gửi định kỳ sau sẽ bù. */
    private void publishSafely(String reason) {
        try {
            publishNow();
        } catch (RuntimeException e) {
            log.warn("Chưa gửi được cấu hình edge ({}): {}", reason, e.getMessage());
        }
    }
}
