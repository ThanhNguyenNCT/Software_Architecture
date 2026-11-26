package vn.edu.hcmut.tmc.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLTransientConnectionException;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;

/** #114: lỗi nào thì listener thử lại, lỗi nào vào DLQ ngay. */
class TransientFailurePredicateTest {

    @Test
    void infrastructureFailuresAreTransientEvenWhenWrapped() {
        assertThat(MessagingConfig.IS_TRANSIENT).accepts(
                wrapped(new CannotGetJdbcConnectionException("pool cạn")),
                wrapped(new CannotCreateTransactionException("không mở được giao dịch")),
                wrapped(new QueryTimeoutException("timeout")),
                wrapped(new IllegalStateException("bọc ngoài", new SQLTransientConnectionException("mất kết nối"))),
                // Rollback lỗi sau khi DB cắt connection (chuỗi thật, xem RealDbFailureClassificationTests)
                wrapped(new org.springframework.orm.jpa.JpaSystemException(new org.hibernate.TransactionException(
                        "Unable to rollback against JDBC Connection", new java.sql.SQLException("Connection is closed")))),
                wrapped(new java.sql.SQLException("terminating connection due to administrator command", "57P01")),
                wrapped(new java.sql.SQLException("connection failure", "08006")));
    }

    @Test
    void cyclicCauseChainTerminates() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);
        assertThat(MessagingConfig.IS_TRANSIENT).rejects(a);
    }

    @Test
    void badMessagesAndConstraintViolationsAreNotRetried() {
        assertThat(MessagingConfig.IS_TRANSIENT).rejects(
                wrapped(new DataIntegrityViolationException("vi phạm CHECK")),
                wrapped(new MessageConversionException("JSON sai")),
                wrapped(new NullPointerException("eventId")),
                new RuntimeException("không có cause"));
    }

    private static Throwable wrapped(Throwable cause) {
        return new ListenerExecutionFailedException("Listener threw exception", cause);
    }
}
