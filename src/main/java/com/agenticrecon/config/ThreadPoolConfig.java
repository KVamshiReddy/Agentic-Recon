package com.agenticrecon.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
@RequiredArgsConstructor
@Slf4j
public class ThreadPoolConfig {

    private final ReconciliationProperties reconciliationProperties;

    /**
     * Break detection is per-symbol, independent, and dominated by database
     * round trips. Threads spend most of their life blocked on I/O, so the
     * pool is deliberately oversubscribed relative to core count.
     */
    @Bean(name = "reconciliationExecutor")
    public ExecutorService reconciliationExecutor() {
        int cores = Runtime.getRuntime().availableProcessors();
        int configured = reconciliationProperties.getThreadPoolSize();
        int threadPoolSize = configured > 0 ? configured : cores * 10;

        log.info("Reconciliation executor — cores={} poolSize={}", cores, threadPoolSize);

        return Executors.newFixedThreadPool(threadPoolSize);
    }

}
