package com.agenticrecon;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Health and metrics are served on the management port without a sign-in, and
 * never on the app's own port.
 *
 * Spring Boot turns metrics export off in tests; this test turns it back on.
 */
@AutoConfigureObservability(tracing = false)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@Import(TestcontainersConfiguration.class)
class ManagementPortTest {

    @LocalServerPort
    private int appPort;

    @LocalManagementPort
    private int managementPort;

    private final RestClient http = RestClient.builder()
            .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> { })
            .build();

    @Test
    void healthAndMetricsAreOnTheManagementPort() {
        String health = http.get().uri("http://127.0.0.1:" + managementPort + "/actuator/health")
                .retrieve().body(String.class);
        assertThat(health).contains("\"status\":\"UP\"");

        String metrics = http.get().uri("http://127.0.0.1:" + managementPort + "/actuator/prometheus")
                .retrieve().body(String.class);
        assertThat(metrics).contains("recon_monitor_last_check").contains("application=\"agentic-recon\"");
    }

    @Test
    void metricsAreNotOnTheAppPort() {
        String body = http.get().uri("http://127.0.0.1:" + appPort + "/actuator/prometheus")
                .retrieve().body(String.class);
        assertThat(body == null ? "" : body).doesNotContain("recon_monitor_last_check");
    }

}
