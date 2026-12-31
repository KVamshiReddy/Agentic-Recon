package com.agenticrecon.triage;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.fix.FixFinder;
import com.agenticrecon.fix.FixKind;
import com.agenticrecon.fix.ProposedFix;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecordRepository;
import com.agenticrecon.triage.TriageFinding.Cause;
import com.agenticrecon.triage.TriageFinding.Confidence;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The triage agent with a fake model: never calls Bedrock. */
class AiBreakTriagerTest {

    private static final String GOOD_ANSWER = """
            Here is my answer:
            ```json
            {"likelyCause": "The clearing house rounded each fill separately.",
             "evidence": "Settled 0.99 equals the per-fill rounded total 0.99.",
             "nextStep": "Close it as explained.", "escalate": false, "confidence": "high"}
            ```""";

    private final AuditService auditService = mock(AuditService.class);
    private final FixFinder fixFinder = mock(FixFinder.class);

    @Test
    void readsAnAnswerWrappedInTextAndACodeFence() {
        TriageFinding finding = triager(answering(GOOD_ANSWER), 3).check(GOOD_ANSWER);

        assertThat(finding).isNotNull();
        assertThat(finding.likelyCause()).isEqualTo("The clearing house rounded each fill separately.");
        assertThat(finding.escalate()).isFalse();
        assertThat(finding.confidence()).isEqualTo(Confidence.HIGH);
    }

    @Test
    void refusesAnswersWithoutACauseANextStepOrAClearEscalateFlag() {
        AiBreakTriager triager = triager(answering(GOOD_ANSWER), 3);

        assertThat(triager.check("I think it is rounding.")).isNull();
        assertThat(triager.check("{\"nextStep\": \"x\", \"escalate\": true}")).isNull();
        assertThat(triager.check("{\"likelyCause\": \"x\", \"escalate\": true}")).isNull();
        assertThat(triager.check("{\"likelyCause\": \"x\", \"nextStep\": \"y\", \"escalate\": \"yes\"}")).isNull();
    }

    @Test
    void readsTheCauseAndTreatsAnUnlistedOneAsUnknown() {
        AiBreakTriager triager = triager(answering(GOOD_ANSWER), 3);
        String rest = "\"likelyCause\": \"x\", \"nextStep\": \"y\", \"escalate\": true}";

        assertThat(triager.check("{\"cause\": \"duplicate_fill\", " + rest).cause()).isEqualTo(Cause.DUPLICATE_FILL);
        assertThat(triager.check("{\"cause\": \"SUNSPOTS\", " + rest).cause()).isEqualTo(Cause.UNKNOWN);
        assertThat(triager.check("{" + rest).cause()).isEqualTo(Cause.UNKNOWN);
    }

    @Test
    void unknownConfidenceCountsAsLowAndLongTextIsShortened() {
        String longCause = "x".repeat(2000);
        TriageFinding finding = triager(answering(GOOD_ANSWER), 3).check(
                "{\"likelyCause\": \"" + longCause + "\", \"nextStep\": \"y\", \"escalate\": true, "
                        + "\"confidence\": \"pretty sure\"}");

        assertThat(finding.confidence()).isEqualTo(Confidence.LOW);
        assertThat(finding.likelyCause()).hasSize(AiBreakTriager.MAX_TEXT_LENGTH + 1);
        assertThat(finding.evidence()).isEqualTo("none given");
    }

    @Test
    void sendsTheBreakAndSettingsButNoCompanyOrPeople() {
        RecordingModel model = answering(GOOD_ANSWER);

        TriageFinding finding = triager(model, 3).investigate(criticalBreak(), profile());

        assertThat(finding.nextStep()).isEqualTo("Close it as explained.");
        String sent = model.userMessages.get(0);
        assertThat(sent).contains("\"symbol\":\"AAPL\"", "\"kind\":\"CRITICAL\"",
                "\"differenceLedgerMinusSettled\":\"0.50000000\"", "\"settlementDecimalPlaces\":2",
                "\"direction\":\"our ledger has more than was settled\"");
        assertThat(sent).doesNotContain("companyId", "user_");
    }

    @Test
    void stopsAModelThatKeepsCallingTools() {
        when(auditService.trail(any(), any(), any())).thenReturn(List.of());
        ChatModel endless = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                AssistantMessage.ToolCall call = new AssistantMessage.ToolCall("id-" + System.nanoTime(), "function",
                        "history", "{}");
                return new ChatResponse(List.of(new Generation(
                        AssistantMessage.builder().content("").toolCalls(List.of(call)).build())));
            }
        };

        assertThatThrownBy(() -> triager(endless, 2).investigate(criticalBreak(), profile()))
                .isInstanceOf(TriageFailedException.class)
                .hasMessageContaining("stopped after 2 rounds");
    }

    @Test
    void aCauseTheFiguresRuleOutIsSentBackOnce() {
        // Our ledger has more than was settled, so no fill can be missing from it.
        RecordingModel model = answering(answerWithCause("MISSING_FILL"), answerWithCause("UNKNOWN"));

        TriageFinding finding = triager(model, 3).investigate(criticalBreak(), profile());

        assertThat(finding.cause()).isEqualTo(Cause.UNKNOWN);
        assertThat(model.userMessages).anySatisfy(sent -> assertThat(sent)
                .contains("MISSING_FILL").contains("our ledger has more than was settled"));
    }

    @Test
    void anAnswerThatOverlooksAProvenFixIsSentBack() {
        when(fixFinder.find(any(), any())).thenReturn(List.of(new ProposedFix(FixKind.CANCEL_DUPLICATE, "F2",
                LocalDate.of(2026, 12, 10), null, "Fill F2 looks like a second copy of F1.")));
        RecordingModel model = answering(answerWithCause("UNKNOWN"), answerWithCause("DUPLICATE_FILL"));

        assertThat(triager(model, 3).investigate(criticalBreak(), profile()).cause()).isEqualTo(Cause.DUPLICATE_FILL);
    }

    @Test
    void anAnswerThatStaysImpossibleIsRefused() {
        for (String cause : List.of("MISSING_FILL", "DUPLICATE_FILL", "WRONG_TRADE_DATE", "NOT_SETTLED")) {
            RecordingModel model = answering(answerWithCause(cause));

            assertThatThrownBy(() -> triager(model, 3).investigate(criticalBreak(), profile()))
                    .as(cause)
                    .isInstanceOf(TriageFailedException.class)
                    .hasMessageContaining("contradicts the figures");
        }
    }

    @Test
    void anUnreachableModelRecordsNothingAndSaysSo() {
        ChatModel down = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new IllegalStateException("connection refused");
            }
        };

        assertThatThrownBy(() -> triager(down, 3).investigate(criticalBreak(), profile()))
                .isInstanceOf(TriageFailedException.class)
                .hasMessageContaining("could not be reached");
    }

    @Test
    void auditActorsAreDescribedWithoutNames() {
        assertThat(TriageTools.kindOfActor("system")).isEqualTo("system");
        assertThat(TriageTools.kindOfActor("alice")).isEqualTo("a person");
        assertThat(TriageTools.kindOfActor("apikey:feed")).isEqualTo("a program (API key)");
        assertThat(TriageTools.kindOfActor(BreakTriageService.ACTOR)).isEqualTo("AI triage");
    }

    // --- helpers ---

    private AiBreakTriager triager(ChatModel model, int maxToolRounds) {
        return new AiBreakTriager(model, new ObjectMapper(), mock(TradeRecordRepository.class),
                mock(SettlementRecordRepository.class), mock(BreakRepository.class), auditService,
                fixFinder, maxToolRounds);
    }

    private static RecordingModel answering(String... answers) {
        return new RecordingModel(answers);
    }

    private static String answerWithCause(String cause) {
        return "{\"cause\": \"" + cause + "\", \"likelyCause\": \"x\", \"nextStep\": \"y\", \"escalate\": true}";
    }

    /** Answers with fixed texts, repeating the last, and remembers what it was sent. */
    private static final class RecordingModel implements ChatModel {

        private final String[] answers;
        private int calls;
        private final List<String> userMessages = new ArrayList<>();

        private RecordingModel(String... answers) {
            this.answers = answers;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            for (Message message : prompt.getUserMessages()) {
                userMessages.add(message.getText());
            }
            String answer = answers[Math.min(calls, answers.length - 1)];
            calls++;
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }

    }

    private static Break criticalBreak() {
        return Break.builder().companyId(7L).breakId("BRK-1").runId("RUN-1").tradeDate(LocalDate.of(2026, 12, 10))
                .symbol("AAPL").internalPosition(new BigDecimal("1.50000000")).settlementPosition(new BigDecimal("1.00"))
                .difference(new BigDecimal("0.5")).category(BreakCategory.CRITICAL).status(BreakStatus.ESCALATED)
                .build();
    }

    private static ReconciliationProfile profile() {
        return ReconciliationProfile.builder().companyId(7L).ledgerScale(8).settlementScale(2)
                .settlementRounding(RoundingMode.HALF_UP).roundingThreshold(new BigDecimal("0.005"))
                .criticalThreshold(new BigDecimal("0.1")).autoResolveEnabled(true).build();
    }

}
