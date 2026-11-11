package vn.edu.hcmut.tmc.attendance.infrastructure;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Topology RabbitMQ cho chặng edge -> trung tâm (ADR-07): exchange topic durable, queue durable
 * ở core, message lỗi định dạng đi vào dead-letter queue thay vì bị đẩy lại vô hạn.
 */
@Configuration(proxyBeanMethods = false)
class AttendanceMessaging {

    static final String EXCHANGE = "tmc.attendance";
    static final String ROUTING_KEY = "attendance.event.recorded";
    static final String QUEUE = "core.attendance-events";
    static final String DEAD_LETTER_EXCHANGE = "tmc.attendance.dlx";
    static final String DEAD_LETTER_QUEUE = "core.attendance-events.dlq";

    @Bean
    TopicExchange attendanceExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Configuration(proxyBeanMethods = false)
    @Profile(Profiles.CORE)
    static class CoreQueues {

        @Bean
        TopicExchange attendanceDeadLetterExchange() {
            return new TopicExchange(DEAD_LETTER_EXCHANGE, true, false);
        }

        @Bean
        Queue attendanceQueue() {
            return QueueBuilder.durable(QUEUE)
                    .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                    .deadLetterRoutingKey(ROUTING_KEY)
                    .build();
        }

        @Bean
        Queue attendanceDeadLetterQueue() {
            return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
        }

        @Bean
        Binding attendanceBinding() {
            return BindingBuilder.bind(attendanceQueue()).to(attendanceExchange()).with(ROUTING_KEY);
        }

        @Bean
        Binding attendanceDeadLetterBinding() {
            return BindingBuilder.bind(attendanceDeadLetterQueue()).to(attendanceDeadLetterExchange()).with("#");
        }

        private TopicExchange attendanceExchange() {
            return new TopicExchange(EXCHANGE, true, false);
        }
    }
}
