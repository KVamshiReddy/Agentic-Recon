package com.agenticrecon.monitoring;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs {@link OperationsMonitor#check()} at a regular interval, and refuses to
 * start with the metrics on the app's public port.
 *
 * Health and metrics are served on their own port ({@code management.server.port},
 * 8081 by default), reachable only from inside the network. The metrics name
 * every company, so they must never share the port people and agents use.
 */
@Configuration
public class MonitoringConfig {

    public MonitoringConfig(@Value("${server.port:8080}") int serverPort,
                            @Value("${management.server.port:-1}") int managementPort) {
        // Unset means "the app's port". 0 means a random free port each (tests), so never the same one.
        if (managementPort < 0 || (managementPort > 0 && managementPort == serverPort)) {
            throw new IllegalStateException("management.server.port (MANAGEMENT_PORT) must be set and differ"
                    + " from the app's port " + serverPort + ": the metrics list every company and must not be"
                    + " served to people and agents.");
        }
    }

    /** Off with app.monitoring.scheduled-checks=false (the tests call the check themselves). */
    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(name = "app.monitoring.scheduled-checks", havingValue = "true", matchIfMissing = true)
    @Slf4j
    static class ScheduledChecks {

        private final OperationsMonitor monitor;

        ScheduledChecks(OperationsMonitor monitor) {
            this.monitor = monitor;
            log.info("Operations checks are on: failed runs and ageing breaks are reported");
        }

        @Scheduled(initialDelayString = "${app.monitoring.initial-delay:30s}",
                fixedDelayString = "${app.monitoring.check-interval:1m}")
        void check() {
            try {
                monitor.check();
            } catch (RuntimeException e) {
                // Database down, for example. The next check tries again.
                log.error("Operations check failed: {}", e.toString());
            }
        }

    }

}
