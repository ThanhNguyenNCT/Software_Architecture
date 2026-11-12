package vn.edu.hcmut.tmc.attendance.infrastructure;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.attendance.domain.EventPublisher;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter edge: publish lên exchange {@value AttendanceMessaging#EXCHANGE}, message persistent (mặc định
 * của converter), chờ publisher confirm. Dùng RabbitTemplate riêng có {@code mandatory = true}: message
 * không route được (queue của core chưa khai báo) bị trả về và coi là lỗi, outbox giữ lại để gửi sau.
 * Không dùng chung template của Spring để không đổi hành vi publish của module edgesync.
 */
@Component
@Profile(Profiles.EDGE)
class RabbitEventPublisher implements EventPublisher {

    static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);

    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    @Autowired
    RabbitEventPublisher(ConnectionFactory connectionFactory, MessageConverter converter) {
        this(mandatoryTemplate(connectionFactory, converter), CONFIRM_TIMEOUT);
    }

    /** Cho unit test: template giả lập confirm/return, thời gian chờ ngắn. */
    RabbitEventPublisher(RabbitTemplate rabbitTemplate, Duration confirmTimeout) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = confirmTimeout;
    }

    private static RabbitTemplate mandatoryTemplate(ConnectionFactory connectionFactory, MessageConverter converter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(converter);
        template.setMandatory(true);
        return template;
    }

    @Override
    public void publish(RecordedEvent recorded) {
        CorrelationData correlation = new CorrelationData(recorded.event().eventId().toString());
        rabbitTemplate.convertAndSend(AttendanceMessaging.EXCHANGE, AttendanceMessaging.ROUTING_KEY, recorded,
                correlation);
        CorrelationData.Confirm confirm;
        try {
            confirm = correlation.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Bị ngắt khi chờ confirm", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Không nhận được confirm trong " + confirmTimeout, e);
        }
        if (!confirm.ack()) {
            throw new IllegalStateException("Broker nack: " + confirm.reason());
        }
        if (correlation.getReturned() != null) {
            throw new IllegalStateException("Message không route được: " + correlation.getReturned().getReplyText());
        }
    }
}
