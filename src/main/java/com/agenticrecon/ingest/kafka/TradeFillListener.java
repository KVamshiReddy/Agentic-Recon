package com.agenticrecon.ingest.kafka;

import com.agenticrecon.auth.Company;
import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.NotFoundException;
import com.agenticrecon.ingest.TradeRequest;
import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.LedgerService.RecordResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Reads trade fills from the Kafka topic and records them in the ledger, through
 * the same LedgerService.record call as the REST API and the simulator.
 *
 * Redelivery is safe: a fill already in the ledger comes back as DUPLICATE and
 * counts as handled. Any exception thrown here goes to the error handler in
 * {@link KafkaIngestConfig}, which retries or sends the message to the
 * dead-letter topic.
 */
@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class TradeFillListener {

    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final CompanyRepository companyRepository;
    private final LedgerService ledgerService;

    @KafkaListener(topics = "${app.kafka.topics.fills}")
    public void onMessage(ConsumerRecord<String, String> record) throws JsonProcessingException {
        RecordResult result = handle(record.value());
        if (result == RecordResult.RECORDED) {
            log.debug("Fill from Kafka recorded: partition={} offset={} key={}",
                    record.partition(), record.offset(), record.key());
        } else {
            log.info("Fill from Kafka already in the ledger, skipped: partition={} offset={} key={}",
                    record.partition(), record.offset(), record.key());
        }
    }

    /** Parses, checks and records one message. */
    RecordResult handle(String json) throws JsonProcessingException {
        if (json == null || json.isBlank()) {
            throw new BadRequestException("empty message");
        }

        TradeFillMessage message = objectMapper.readValue(json, TradeFillMessage.class);

        if (message.companyCode() == null || message.companyCode().isBlank()) {
            throw new BadRequestException("companyCode is missing");
        }
        Optional<Company> company = companyRepository.findByCode(message.companyCode());
        if (company.isEmpty()) {
            throw new NotFoundException("no company with code " + message.companyCode());
        }

        TradeRequest request = message.toRequest();
        validate(request);

        return ledgerService.record(request.toEvent(company.get().getId()));
    }

    /** The same Bean Validation rules as POST /api/trades. */
    private void validate(TradeRequest request) {
        Set<ConstraintViolation<TradeRequest>> violations = validator.validate(request);
        if (violations.isEmpty()) {
            return;
        }

        List<String> errors = new ArrayList<>();
        for (ConstraintViolation<TradeRequest> violation : violations) {
            errors.add(violation.getPropertyPath() + " " + violation.getMessage());
        }
        // Sorted so the same bad message always gives the same error text.
        errors.sort(null);

        // The errors go into the message itself: it is what the dead-letter
        // topic records in its exception header.
        throw new BadRequestException("invalid fill: " + String.join("; ", errors), errors);
    }

}
