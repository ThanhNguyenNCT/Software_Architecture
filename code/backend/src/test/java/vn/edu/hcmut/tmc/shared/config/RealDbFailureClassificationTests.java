package vn.edu.hcmut.tmc.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.zaxxer.hikari.HikariDataSource;

import vn.edu.hcmut.tmc.attendance.application.RecordAttendance;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.Direction;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * #114, review PR #116: lỗi mà PostgreSQL thật gây ra khi DB core khởi động lại (connection bị cắt giữa
 * giao dịch) phải được xếp là tạm thời. Lúc này rollback cũng lỗi và Spring ném lỗi rollback thay cho lỗi
 * gốc, nên test với exception tự tạo không bắt được ca này. Không cần RabbitMQ.
 */
@SpringBootTest(properties = "tmc.edge-config.republish-interval=1h")
@ActiveProfiles("core")
@Import(TestcontainersConfiguration.class)
class RealDbFailureClassificationTests {

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    RecordAttendance recordAttendance;

    @Test
    void connectionKilledMidTransactionIsTransientAndRetrySucceeds() {
        RecordedEvent recorded = event();

        // Cùng ngữ nghĩa giao dịch với @Transactional của RecordAttendance.record mà listener gọi.
        Throwable error = catchThrowable(() -> new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
            killBackend(jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single());
            recordAttendance.record(recorded);
        }));

        assertThat(error).as("DB cắt connection phải làm giao dịch lỗi").isNotNull();
        assertThat(MessagingConfig.IS_TRANSIENT.test(error))
                .as("phải thử lại, không vào DLQ: %s", chain(error))
                .isTrue();

        // Lần thử lại: pool đã bỏ connection chết, sự kiện được ghi đúng một lần.
        assertThat(recordAttendance.record(recorded)).isTrue();
        assertThat(jdbc.sql("SELECT count(*) FROM core.attendance_event WHERE event_id = :id")
                .param("id", recorded.event().eventId()).query(Integer.class).single()).isEqualTo(1);
    }

    private void killBackend(int pid) {
        HikariDataSource hikari = (HikariDataSource) dataSource;
        try (Connection admin = DriverManager.getConnection(hikari.getJdbcUrl(), hikari.getUsername(),
                hikari.getPassword())) {
            admin.createStatement().execute("SELECT pg_terminate_backend(" + pid + ")");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RecordedEvent event() {
        return new RecordedEvent(new AttendanceEvent(UUID.randomUUID(), "T-G01", 100042, Direction.IN, Instant.now(),
                "v1.test", 59811960, 1, "AAAAAAAAAAA", ScanResult.DENIED, "qr-expired", false), "T-K01");
    }

    private static String chain(Throwable error) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = error; t != null; t = t.getCause()) {
            sb.append(" -> ").append(t.getClass().getName());
        }
        return sb.toString();
    }
}
