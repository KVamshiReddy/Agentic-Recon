package com.agenticrecon.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * One clock for the whole application, in the market time zone. Everything that
 * needs "now" or "today" asks this bean, so tests can pin time and the server's
 * own time zone never leaks into trade dates.
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock(ReconciliationProperties properties) {
        return Clock.system(properties.zone());
    }

}
