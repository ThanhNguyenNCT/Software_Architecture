package vn.edu.hcmut.tmc.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerEndpoint;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.CannotCreateTransactionException;

import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * #114: listener RabbitMQ (factory mặc định mà AttendanceEventListener dùng) thử lại khi DB lỗi tạm thời và
 * chỉ vào DLQ khi hết lượt; lỗi không tạm thời vào DLQ ngay. Dùng queue tạm riêng để không tranh message
 * với consumer core.attendance-events của các context test khác còn trong cache.
 */
@SpringBootTest(properties = "tmc.edge-config.republish-interval=1h")
@ActiveProfiles("core")
@Import(TestcontainersConfiguration.class)
class ListenerRetryTests {

    @Autowired
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory;

    @Autowired
    AmqpAdmin admin;

    @Autowired
    RabbitTemplate rabbitTemplate;

    private final String queue = "test.retry." + UUID.randomUUID();
    private final String deadLetters = queue + ".dlq";
    private SimpleMessageListenerContainer container;

    @AfterEach
    void tearDown() {
        if (container != null) {
            container.stop();
        }
        admin.deleteQueue(queue);
        admin.deleteQueue(deadLetters);
    }

    @Test
    void transientDbFailureIsRetriedAndNeverDeadLettered() {
        AtomicInteger calls = listen(call -> {
            if (call <= 2) {
                throw new CannotGetJdbcConnectionException("DB core đang khởi động lại");
            }
        });

        send();

        await().atMost(Duration.ofSeconds(15)).until(() -> calls.get() == 3);
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(4))
                .until(() -> deadLetterCount() == 0 && calls.get() == 3);
        assertThat(messageCount(queue)).isZero();
    }

    @Test
    void permanentFailureGoesToDlqWithoutRetry() {
        AtomicInteger calls = listen(call -> {
            throw new DataIntegrityViolationException("vi phạm attendance_event_employee_u32");
        });

        send();

        await().atMost(Duration.ofSeconds(5)).until(() -> deadLetterCount() == 1);
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(4)).until(() -> calls.get() == 1);
    }

    @Test
    void transientFailureThatOutlastsRetriesEndsInDlq() {
        AtomicInteger calls = listen(call -> {
            throw new CannotCreateTransactionException("DB core không phản hồi");
        });

        send();

        // 1 lần đầu + 4 lần thử lại, chờ 1 + 2 + 4 + 8 s
        await().atMost(Duration.ofSeconds(25)).until(() -> deadLetterCount() == 1);
        assertThat(calls.get()).isEqualTo(5);
    }

    private AtomicInteger listen(IntConsumer onCall) {
        admin.declareQueue(QueueBuilder.durable(deadLetters).build());
        admin.declareQueue(QueueBuilder.durable(queue)
                .deadLetterExchange("")
                .deadLetterRoutingKey(deadLetters)
                .build());
        AtomicInteger calls = new AtomicInteger();
        SimpleRabbitListenerEndpoint endpoint = new SimpleRabbitListenerEndpoint();
        endpoint.setId(queue);
        endpoint.setQueueNames(queue);
        endpoint.setMessageListener((MessageListener) (Message message) -> onCall.accept(calls.incrementAndGet()));
        container = rabbitListenerContainerFactory.createListenerContainer(endpoint);
        container.start();
        return calls;
    }

    private void send() {
        rabbitTemplate.convertAndSend("", queue, "{\"probe\":true}");
    }

    private long deadLetterCount() {
        return messageCount(deadLetters);
    }

    private long messageCount(String name) {
        QueueInformation info = admin.getQueueInfo(name);
        return info == null ? -1 : info.getMessageCount();
    }
}
