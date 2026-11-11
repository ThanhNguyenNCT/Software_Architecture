package vn.edu.hcmut.tmc.edgesync;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Topology core -> edge: exchange fanout durable; mỗi edge một queue durable đặt tên theo mã nhà máy,
 * giới hạn 1 message và bỏ message cũ khi đầy (chỉ ảnh chụp mới nhất có giá trị).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class EdgeSyncMessaging {

    static final String EXCHANGE = "tmc.edge-config";

    @Bean
    FanoutExchange edgeConfigExchange() {
        return new FanoutExchange(EXCHANGE, true, false);
    }

    @Configuration(proxyBeanMethods = false)
    @Profile(Profiles.EDGE)
    static class EdgeQueue {

        @Bean
        Queue edgeConfigQueue(@Value("${tmc.edge.site-id}") String siteId) {
            return QueueBuilder.durable("edge." + siteId + ".config")
                    .maxLength(1)
                    .overflow(QueueBuilder.Overflow.dropHead)
                    .build();
        }

        @Bean
        Binding edgeConfigBinding(Queue edgeConfigQueue, FanoutExchange edgeConfigExchange) {
            return BindingBuilder.bind(edgeConfigQueue).to(edgeConfigExchange);
        }
    }
}
