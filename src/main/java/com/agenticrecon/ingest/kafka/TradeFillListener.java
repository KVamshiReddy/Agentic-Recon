package com.agenticrecon.ingest.kafka;

import com.agenticrecon.auth.Company;
import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.NotFoundException;
import com.agenticrecon.ingest.TradeRequest;
import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.LedgerService.CancelResult;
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

    /** Actor recorded in the audit trail for a cancel that came from Kafka. */
    static final String ACTOR = "kafka";

    @KafkaListener(topics = "${app.kafka.topics.fills}")
    public void onMessage(ConsumerRecord<String, String> record) throws JsonProcessingException {
        String outcome = handle(record.value());
        log.debug("Kafka message handled ({}): partition={} offset={} key={}",
                outcome, record.partition(), record.offset(), record.key());
    }

    /**
     * Parses, checks and records one message: a fill, or the cancel of one.
     *
     * @return what happened, for the log
     */
    String handle(String json) throws JsonProcessingException {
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

        Long companyId = company.get().getId();
        if (message.isCancel()) {
            return cancel(companyId, message);
        }
        if (message.type() != null && !TradeFillMessage.TYPE_FILL.equals(message.type())) {
            throw new BadRequestException("type must be FILL or CANCEL, not " + message.type());
        }

        TradeRequest request = message.toRequest();
        validate(request);

        RecordResult result = ledgerService.record(request.toEvent(companyId));
        if (result == RecordResult.DUPLICATE) {
            log.info("Fill from Kafka already in the ledger, skipped: fillId={}", message.fillId());
        }
        return result.name();
    }

    /** A cancel needs the fill id, its trade date and why. A redelivered cancel changes nothing. */
    private String cancel(Long companyId, TradeFillMessage message) {
        List<String> errors = new ArrayList<>();
        if (message.fillId() == null || message.fillId().isBlank()) {
            errors.add("fillId is missing");
        }
        if (message.tradeDate() == null) {
            errors.add("tradeDate is missing");
        }
        if (message.reason() == null || message.reason().isBlank()) {
            errors.add("reason is missing");
        } else if (message.reason().length() > 1000) {
            errors.add("reason is longer than 1000 characters");
        }
        if (!errors.isEmpty()) {
            throw new BadRequestException("invalid cancel: " + String.join("; ", errors), errors);
        }
        CancelResult result = ledgerService.cancel(companyId, message.fillId(), message.tradeDate(),
                message.reason().strip(), ACTOR);
        return result.name();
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
