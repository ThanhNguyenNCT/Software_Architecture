package vn.edu.hcmut.tmc.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * PostgreSQL + RabbitMQ thật, cùng image với code/infra/docker-compose.yml.
 *
 * <p>Một cặp container cho cả JVM test: các context (core,edge / chỉ edge / chỉ core) dùng chung, như
 * khi triển khai mọi vai trỏ vào cùng một PostgreSQL và một broker. Spring khởi động container ở context
 * đầu tiên (start lần sau không làm gì) và dừng khi context đóng lúc JVM test kết thúc; Ryuk dọn phần còn lại.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
    private static final RabbitMQContainer RABBIT =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:3.13-management-alpine"));

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return POSTGRES;
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return RABBIT;
    }
}
