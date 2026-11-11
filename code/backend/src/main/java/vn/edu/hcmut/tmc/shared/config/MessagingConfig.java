package vn.edu.hcmut.tmc.shared.config;

import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Mọi message RabbitMQ (attendance edge -> core, edgesync core -> edge) gửi dạng JSON. */
@Configuration(proxyBeanMethods = false)
class MessagingConfig {

    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
