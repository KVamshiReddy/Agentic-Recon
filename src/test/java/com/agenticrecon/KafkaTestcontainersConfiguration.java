package com.agenticrecon;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A throwaway Kafka broker in Docker, for the tests that turn Kafka ingestion
 * on. Spring Boot points spring.kafka.bootstrap-servers at it automatically
 * (@ServiceConnection). Kept apart from TestcontainersConfiguration so the
 * other tests don't start a broker they never use.
 *
 * The image matches compose.yaml.
 */
@TestConfiguration(proxyBeanMethods = false)
public class KafkaTestcontainersConfiguration {

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        return new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.1"));
    }

}
