package vn.edu.hcmut.tmc.attendance.infrastructure;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.Direction;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;

/**
 * Các nhánh lỗi của publisher mà test tích hợp không tạo ra được: broker nack, không có confirm, message
 * không route được. Cả ba phải ném lỗi để RelayOutbox giữ dòng outbox và gửi lại sau.
 */
class RabbitEventPublisherTest {

    private static final RecordedEvent EVENT = new RecordedEvent(new AttendanceEvent(UUID.randomUUID(), "G1", 100042,
            Direction.IN, Instant.now(), "code", 1, 1, "tlb7Y0pF_dM", ScanResult.GRANTED, null, false), "K1");

    /** Publisher dùng template giả; {@code broker} quyết định chuyện gì xảy ra với CorrelationData. */
    private static RabbitEventPublisher publisher(Consumer<CorrelationData> broker) {
        RabbitTemplate template = mock(RabbitTemplate.class);
        doAnswer(inv -> {
            broker.accept(inv.getArgument(3));
            return null;
        }).when(template).convertAndSend(eq(AttendanceMessaging.EXCHANGE), eq(AttendanceMessaging.ROUTING_KEY),
                any(Object.class), any(CorrelationData.class));
        return new RabbitEventPublisher(template, Duration.ofMillis(200));
    }

    @Test
    void ackReturnsNormally() {
        var p = publisher(cd -> cd.getFuture().complete(new CorrelationData.Confirm(true, null)));
        assertThatCode(() -> p.publish(EVENT)).doesNotThrowAnyException();
    }

    @Test
    void nackThrows() {
        var p = publisher(cd -> cd.getFuture().complete(new CorrelationData.Confirm(false, "queue full")));
        assertThatThrownBy(() -> p.publish(EVENT)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nack").hasMessageContaining("queue full");
    }

    @Test
    void missingConfirmTimesOut() {
        var p = publisher(cd -> { });
        assertThatThrownBy(() -> p.publish(EVENT)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("confirm");
    }

    /** Queue của core chưa khai báo: broker vẫn ack nhưng trả message về (mandatory). */
    @Test
    void unroutableMessageThrowsEvenWhenAcked() {
        var p = publisher(cd -> {
            cd.setReturned(new ReturnedMessage(new Message(new byte[0], new MessageProperties()), 312, "NO_ROUTE",
                    AttendanceMessaging.EXCHANGE, AttendanceMessaging.ROUTING_KEY));
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
        });
        assertThatThrownBy(() -> p.publish(EVENT)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NO_ROUTE");
    }

    @Test
    void interruptedWhileWaitingThrowsAndKeepsInterruptFlag() {
        var p = publisher(cd -> Thread.currentThread().interrupt());
        try {
            assertThatThrownBy(() -> p.publish(EVENT)).isInstanceOf(IllegalStateException.class);
            org.assertj.core.api.Assertions.assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
