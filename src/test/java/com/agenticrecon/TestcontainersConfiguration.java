package com.agenticrecon;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Gives each Spring test context its own throwaway PostgreSQL, started in
 * Docker. Spring Boot points the datasource at it automatically
 * (@ServiceConnection), so the tests never touch your real database.
 *
 * Requires Docker to be running. The image matches the PostgreSQL 16 used in
 * development.
 *
 * Test classes with the same configuration share one context, and so one
 * database. A class that needs a database of its own gives itself a different
 * configuration, for example a distinct "test.database" property.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgres() {
        return new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));
    }

}
