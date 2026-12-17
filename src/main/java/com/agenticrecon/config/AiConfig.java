package com.agenticrecon.config;

import com.agenticrecon.settlement.AiColumnSuggester;
import com.agenticrecon.settlement.ColumnSuggester;
import com.agenticrecon.settlement.CsvTable;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Turns the AI on or off in one place.
 *
 * Spring AI creates a {@link ChatModel} only when a model is configured
 * ({@code spring.ai.model.chat=bedrock-converse}, from the AI_CHAT_MODEL
 * environment variable). Without one, the column suggester is switched off
 * and everything else works as before: files with recognised column names
 * load as they always did, and other files need their columns chosen by hand.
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
