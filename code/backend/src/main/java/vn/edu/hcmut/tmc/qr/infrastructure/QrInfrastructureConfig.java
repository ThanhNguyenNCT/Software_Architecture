package vn.edu.hcmut.tmc.qr.infrastructure;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(QrProperties.class)
class QrInfrastructureConfig {
}
