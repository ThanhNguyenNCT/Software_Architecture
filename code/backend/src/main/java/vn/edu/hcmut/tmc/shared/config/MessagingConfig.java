package vn.edu.hcmut.tmc.shared.config;

import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.List;
import java.util.function.Predicate;

import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.amqp.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Mọi message RabbitMQ (attendance edge -> core, edgesync core -> edge) gửi dạng JSON. */
@Configuration(proxyBeanMethods = false)
class MessagingConfig {

    /**
     * Lỗi hạ tầng có thể tự hết: DB mất kết nối, khởi động lại, hết connection, deadlock, timeout. Gặp các
     * lỗi này listener thử lại; lỗi khác (message sai định dạng, vi phạm CHECK, bug) vào dead-letter queue
     * ngay vì thử lại cũng không qua.
     */
    static final List<Class<? extends Throwable>> TRANSIENT_FAILURES = List.of(
            TransientDataAccessException.class,
            RecoverableDataAccessException.class,
            DataAccessResourceFailureException.class,
            CannotCreateTransactionException.class,
            SQLTransientException.class,
            SQLRecoverableException.class);

    /** Duyệt cả chuỗi cause: listener bọc lỗi thật trong ListenerExecutionFailedException. */
    static final Predicate<Throwable> IS_TRANSIENT = error -> {
        for (Throwable t = error; t != null; t = t.getCause()) {
            for (Class<? extends Throwable> type : TRANSIENT_FAILURES) {
                if (type.isInstance(t)) {
                    return true;
                }
            }
            if (t.getCause() == t) {
                break;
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
