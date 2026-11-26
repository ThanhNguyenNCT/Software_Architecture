package vn.edu.hcmut.tmc.shared.config;

import java.sql.SQLException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.hibernate.exception.JDBCConnectionException;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.amqp.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

/** Mọi message RabbitMQ (attendance edge -> core, edgesync core -> edge) gửi dạng JSON. */
@Configuration(proxyBeanMethods = false)
class MessagingConfig {

    /**
     * Lỗi hạ tầng có thể tự hết: DB mất kết nối, khởi động lại, hết connection, deadlock, timeout. Gặp các
     * lỗi này listener thử lại; lỗi khác (message sai định dạng, vi phạm CHECK, bug) vào dead-letter queue
     * ngay vì thử lại cũng không qua.
     *
     * <p>Khi DB khởi động lại giữa giao dịch, rollback cũng lỗi vì connection đã chết và Spring ném lỗi
     * rollback thay cho lỗi gốc ({@code JpaSystemException} -> {@code org.hibernate.TransactionException} ->
     * {@code SQLException: Connection is closed}). Vì vậy lỗi giao dịch cũng tính là tạm thời. Thử lại an
     * toàn vì giao dịch đã rollback và core ghi bằng {@code ON CONFLICT (event_id) DO NOTHING}.
     */
    static final List<Class<? extends Throwable>> TRANSIENT_FAILURES = List.of(
            TransientDataAccessException.class,
            RecoverableDataAccessException.class,
            DataAccessResourceFailureException.class,
            CannotCreateTransactionException.class,
            TransactionSystemException.class,
            org.hibernate.TransactionException.class,
            JDBCConnectionException.class,
            SQLTransientException.class,
            SQLRecoverableException.class);

    /** SQLState lớp 08 (lỗi kết nối), 53 (hết tài nguyên), 57P (server tắt hoặc khởi động lại). */
    private static final List<String> TRANSIENT_SQL_STATES = List.of("08", "53", "57P");

    /** Duyệt cả chuỗi cause (có chặn vòng lặp): listener bọc lỗi thật trong ListenerExecutionFailedException. */
    static final Predicate<Throwable> IS_TRANSIENT = error -> {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = error; t != null && seen.add(t); t = t.getCause()) {
            for (Class<? extends Throwable> type : TRANSIENT_FAILURES) {
                if (type.isInstance(t)) {
                    return true;
                }
            }
            if (t instanceof SQLException sql && sql.getSQLState() != null
                    && TRANSIENT_SQL_STATES.stream().anyMatch(sql.getSQLState()::startsWith)) {
                return true;
            }
        }
        return false;
    };

    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    /**
     * Số lần và khoảng chờ lấy từ {@code spring.rabbitmq.listener.simple.retry.*}; ở đây chỉ giới hạn thử
     * lại cho lỗi tạm thời (#114).
     */
    @Bean
    RabbitListenerRetrySettingsCustomizer transientOnlyListenerRetry() {
        return settings -> settings.setExceptionPredicate(IS_TRANSIENT);
    }
}
