package com.agenticrecon.ingest.kafka;

import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.NotFoundException;
import com.fasterxml.jackson.core.JacksonException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import java.time.Duration;

/**
 * Kafka ingestion, present only when app.kafka.enabled is true.
 *
 * Messages are read as plain strings and turned into JSON by the listener, not
 * by a Kafka deserializer. A malformed message then fails like any other bad
 * input, and its original text is what lands on the dead-letter topic.
 *
 * What happens when recording a fill fails:
 * - Input that can never be recorded (bad JSON, failed validation, unknown
 *   company, not a business day, too many decimal places) goes straight to the
 *   dead-letter topic. Trying again would give the same answer.
 * - Anything else (the database briefly down, a timeout) is tried again a few
 *   times, then goes to the dead-letter topic.
 * A message is never dropped silently. The dead-letter copy carries the error
 * and the original topic, partition and offset in its headers.
 */
@Configuration
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class KafkaIngestConfig {

    /** Created at startup if missing. In production the topics usually exist already. */
    @Bean
    NewTopic fillsTopic(@Value("${app.kafka.topics.fills}") String name,
                        @Value("${app.kafka.topics.partitions}") int partitions,
                        @Value("${app.kafka.topics.replicas}") int replicas) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }

    @Bean
    NewTopic deadLetterTopic(@Value("${app.kafka.topics.dead-letter}") String name,
                             @Value("${app.kafka.topics.partitions}") int partitions,
                             @Value("${app.kafka.topics.replicas}") int replicas) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }

    /** Spring Boot hands this to the listener container automatically. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<?, ?> kafkaTemplate,
                                          @Value("${app.kafka.topics.dead-letter}") String deadLetterTopic,
                                          @Value("${app.kafka.retry.attempts}") long attempts,
                                          @Value("${app.kafka.retry.interval}") Duration interval) {
        // Partition -1: let Kafka choose, by the message key, as for the original topic.
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (failedRecord, exception) -> new TopicPartition(deadLetterTopic, -1));

        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(interval.toMillis(), attempts));

        // The cause is looked for through the whole exception chain, so these
        // match even when wrapped by the listener container.
        handler.addNotRetryableExceptions(
                JacksonException.class,
                BadRequestException.class,
                NotFoundException.class);
        return handler;
    }

}
