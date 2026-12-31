package com.agenticrecon.config;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.fix.FixFinder;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.AiColumnSuggester;
import com.agenticrecon.settlement.ColumnSuggester;
import com.agenticrecon.settlement.CsvTable;
import com.agenticrecon.settlement.SettlementRecordRepository;
import com.agenticrecon.triage.AiBreakTriager;
import com.agenticrecon.triage.BreakTriager;
import com.agenticrecon.triage.TriageFailedException;
import com.agenticrecon.triage.TriageFinding;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Turns the AI on or off in one place.
 *
 * Spring AI creates a {@link ChatModel} only when a model is configured
 * ({@code spring.ai.model.chat=bedrock-converse}, from the AI_CHAT_MODEL
 * environment variable). Without one, the column suggester and the break
 * triage are switched off and everything else works as before: files with
 * recognised column names load as they always did, other files need their
 * columns chosen by hand, and breaks are looked into by people.
 *
 * Tests replace the {@link ColumnSuggester} bean with a fake, so they never
 * call a real model.
 */
@Configuration
@Slf4j
public class AiConfig {

    @Bean
    public ColumnSuggester columnSuggester(ObjectProvider<ChatModel> chatModel, ObjectMapper objectMapper) {
        ChatModel model = chatModel.getIfAvailable();
        if (model == null) {
            log.info("AI column suggestions are off (set AI_CHAT_MODEL=bedrock-converse to turn them on)");
            return new Disabled();
        }
        log.info("AI column suggestions are on, using {}", model.getClass().getSimpleName());
        return new AiColumnSuggester(model, objectMapper);
    }

    /** Break triage: the same model, with read-only tools. Off together with the column suggestions. */
    @Bean
    public BreakTriager breakTriager(ObjectProvider<ChatModel> chatModel, ObjectMapper objectMapper,
                                     TradeRecordRepository tradeRecordRepository,
                                     SettlementRecordRepository settlementRecordRepository,
                                     BreakRepository breakRepository, AuditService auditService,
                                     FixFinder fixFinder,
                                     @Value("${app.triage.max-tool-rounds}") int maxToolRounds) {
        ChatModel model = chatModel.getIfAvailable();
        if (model == null) {
            return new DisabledTriager();
        }
        log.info("AI break triage is on, at most {} rounds of tool calls per break", maxToolRounds);
        return new AiBreakTriager(model, objectMapper, tradeRecordRepository, settlementRecordRepository,
                breakRepository, auditService, fixFinder, maxToolRounds);
    }

    /** Used when no AI is configured. */
    static final class DisabledTriager implements BreakTriager {

        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public TriageFinding investigate(Break b, ReconciliationProfile profile) {
            throw new TriageFailedException("AI triage is switched off");
        }

    }

    /** Used when no AI is configured. */
    static final class Disabled implements ColumnSuggester {

        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public Suggestion suggest(CsvTable table) {
            return Suggestion.none("AI suggestions are switched off, so choose the columns yourself.");
        }

    }

}
