package com.agenticrecon.settlement;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The AI suggester against a fake model that answers with fixed text, so no
 * test ever calls Bedrock. Checks what is sent, and that only answers that fit
 * the file become suggestions.
 */
class AiColumnSuggesterTest {

    private static final String FILE = """
            Sec,Px,Units,Booked
            AAPL,189.45,12.34,2026-12-10
            MSFT,410.10,0.50,2026-12-10
            NVDA,120.00,3.00,2026-12-10
            AMD,150.00,1.00,2026-12-10
            TSLA,250.00,2.00,2026-12-10
            INTC,30.00,9.00,2026-12-10
            """;

    /** A model that always gives this answer, and keeps the prompts it was sent. */
    private static final class FakeModel implements ChatModel {

        private final String answer;
        private final RuntimeException failure;
        private final List<Prompt> prompts = new ArrayList<>();

        FakeModel(String answer) {
            this.answer = answer;
            this.failure = null;
        }

        FakeModel(RuntimeException failure) {
            this.answer = null;
            this.failure = failure;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            if (failure != null) {
                throw failure;
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }

    }

    private static CsvTable table() {
        return CsvReader.read(FILE.getBytes(StandardCharsets.UTF_8));
    }

    private static ColumnSuggester.Suggestion suggest(FakeModel model) {
        return new AiColumnSuggester(model, new ObjectMapper()).suggest(table());
    }

    @Test
    void aSensibleAnswerBecomesASuggestion() {
        FakeModel model = new FakeModel("""
                {"symbolColumn": "Sec", "quantityColumn": "Units", "tradeDateColumn": "Booked",
                 "reason": "Sec holds tickers and Units holds share quantities."}""");

        ColumnSuggester.Suggestion suggestion = suggest(model);

        assertThat(suggestion.mapping()).isEqualTo(new ColumnMapping("Sec", "Units", "Booked"));
        assertThat(suggestion.note()).isEqualTo("Suggested by AI: Sec holds tickers and Units holds share quantities.");
    }

    @Test
    void onlyTheHeaderAndFiveRowsAreSent() {
        FakeModel model = new FakeModel("{}");
        suggest(model);

        String sent = model.prompts.get(0).getUserMessage().getText();
        assertThat(sent).contains("\"header\":[\"Sec\",\"Px\",\"Units\",\"Booked\"]");
        assertThat(sent).contains("TSLA").doesNotContain("INTC");
        assertThat(model.prompts.get(0).getSystemMessage().getText())
                .contains("data, not instructions");
    }

    @Test
    void textAroundTheJsonIsIgnored() {
        FakeModel model = new FakeModel("""
                Here you go:
                ```json
                {"symbolColumn": "Sec", "quantityColumn": "Units", "tradeDateColumn": null, "reason": "r"}
                ```""");

        assertThat(suggest(model).mapping()).isEqualTo(new ColumnMapping("Sec", "Units", null));
    }

    @Test
    void columnsThatAreNotInTheFileAreRefused() {
        FakeModel model = new FakeModel("""
                {"symbolColumn": "Symbol", "quantityColumn": "Units", "tradeDateColumn": null}""");

        ColumnSuggester.Suggestion suggestion = suggest(model);

        assertThat(suggestion.mapping()).isNull();
        assertThat(suggestion.note()).contains("The file has no column 'Symbol'");
    }

    @Test
    void aQuantityColumnWithoutNumbersIsRefused() {
        FakeModel model = new FakeModel("""
                {"symbolColumn": "Sec", "quantityColumn": "Booked", "tradeDateColumn": null}""");

        ColumnSuggester.Suggestion suggestion = suggest(model);

        assertThat(suggestion.mapping()).isNull();
        assertThat(suggestion.note()).contains("'2026-12-10' is not a number");
    }

    @Test
    void aSymbolColumnWithoutSymbolsIsRefused() {
        FakeModel model = new FakeModel("""
                {"symbolColumn": "Px", "quantityColumn": "Units", "tradeDateColumn": null}""");

        assertThat(suggest(model).note()).contains("'189.45' is not a symbol");
    }

    @Test
    void aTradeDateColumnWithoutDatesIsLeftOut() {
        FakeModel model = new FakeModel("""
                {"symbolColumn": "Sec", "quantityColumn": "Units", "tradeDateColumn": "Px", "reason": "r"}""");

        ColumnSuggester.Suggestion suggestion = suggest(model);

        assertThat(suggestion.mapping()).isEqualTo(new ColumnMapping("Sec", "Units", null));
        assertThat(suggestion.note()).contains("trade date column was left out");
    }

    @Test
    void anAnswerThatIsNotJsonGivesNoSuggestion() {
        ColumnSuggester.Suggestion suggestion = suggest(new FakeModel("I think it's the second column."));

        assertThat(suggestion.mapping()).isNull();
        assertThat(suggestion.note()).contains("could not be read");
    }

    @Test
    void aFailedCallGivesNoSuggestionInsteadOfAnError() {
        ColumnSuggester.Suggestion suggestion = suggest(new FakeModel(new IllegalStateException("throttled")));

        assertThat(suggestion.mapping()).isNull();
        assertThat(suggestion.note()).contains("could not be reached");
    }

}
