package vn.edu.hcmut.tmc.attendance.infrastructure;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.EventPublisher;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter edge: publish lên exchange {@value AttendanceMessaging#EXCHANGE}, message persistent,
 * chờ publisher confirm. Job relay outbox (T43) đọc edge.outbox chưa publish rồi gọi lớp này.
 */
@Component
@Profile(Profiles.EDGE)
class RabbitEventPublisher implements EventPublisher {

    private final RabbitTemplate rabbitTemplate;

    RabbitEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public void publish(AttendanceEvent event) {
        throw new UnsupportedOperationException("T43");
    }
}
