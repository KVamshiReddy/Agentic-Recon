package com.agenticrecon;

import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.monitoring.AlertNotifier;
import com.agenticrecon.monitoring.OperationsAlert;
import com.agenticrecon.monitoring.OperationsMonitor;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.triage.BreakTriager;
import com.agenticrecon.triage.TriageFailedException;
import com.agenticrecon.triage.TriageFinding;
import com.agenticrecon.triage.TriageFinding.Cause;
import com.agenticrecon.triage.TriageFinding.Confidence;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The operations check asks the AI (a fake one here) about new serious breaks
 * and puts what it found in the alert, within its limit per run.
 */
@SpringBootTest(properties = {"test.database=automatic-triage-test", "app.triage.automatic-breaks-per-run=2"})
@Import({TestcontainersConfiguration.class, AutomaticTriageTest.Fakes.class})
class AutomaticTriageTest extends ApiTestSupport {

    static final List<String> asked = new ArrayList<>();
    static final List<OperationsAlert> delivered = new ArrayList<>();
    static boolean aiFails;
    static boolean slackDown;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        BreakTriager fakeBreakTriager() {
            return new BreakTriager() {
                @Override
                public boolean enabled() {
                    return true;
                }

                @Override
                public TriageFinding investigate(Break b, ReconciliationProfile profile) {
                    asked.add(b.getSymbol());
                    if (aiFails) {
                        throw new TriageFailedException("simulated AI outage");
                    }
                    return new TriageFinding(Cause.UNKNOWN, "Fake cause for " + b.getSymbol(), "evidence", "Look.", true,
                            Confidence.HIGH);
                }
            };
        }

        @Bean
        AlertNotifier fakeSlack() {
            return alert -> {
                if (slackDown) {
                    throw new IllegalStateException("simulated Slack outage");
                }
                delivered.add(alert);
            };
        }

    }

    @Autowired
    private OperationsMonitor monitor;
    @Autowired
    private BreakRepository breakRepository;

    @BeforeEach
    void clearFakes() {
        aiFails = false;
        slackDown = false;
        monitor.check();
        asked.clear();
        delivered.clear();
    }

    @Test
    void theAlertSaysWhatTheAgentFoundAboutTheLargestBreaks() throws Exception {
        runWithThreeSeriousBreaks("2026-10-05");

        monitor.check();

        assertThat(asked).containsExactly("CCC", "BBB");
        List<String> details = seriousAlert().details();
        assertThat(details.get(0)).startsWith("CCC").contains("Fake cause for CCC");
        assertThat(details.get(1)).startsWith("BBB").contains("Fake cause for BBB");
        assertThat(details.get(2)).startsWith("AAA").doesNotContain("Fake cause");
        assertThat(breakRepository.findAll()).allSatisfy(
                b -> assertThat(b.getStatus()).isNotEqualTo(BreakStatus.CLOSED));
    }

    @Test
    void theAlertIsSentWithoutFindingsWhenTheAiFails() throws Exception {
        aiFails = true;
        runWithThreeSeriousBreaks("2026-10-06");

        monitor.check();

        assertThat(asked).containsExactly("CCC");
        assertThat(seriousAlert().details()).hasSize(3);
    }

    @Test
    void theAiIsNotAskedAgainWhileTheAlertWaitsForSlack() throws Exception {
        aiFails = true;
        slackDown = true;
        runWithThreeSeriousBreaks("2026-10-07");

        monitor.check();
        monitor.check();
        slackDown = false;
        monitor.check();

        assertThat(asked).hasSize(1);
        assertThat(seriousAlert().details()).hasSize(3);
    }

    @Test
    void aRetriedAlertKeepsTheFindingsAndAsksAboutNoFurtherBreaks() throws Exception {
        slackDown = true;
        runWithThreeSeriousBreaks("2026-10-08");
        monitor.check();
        slackDown = false;
        monitor.check();

        assertThat(asked).containsExactly("CCC", "BBB");
        assertThat(seriousAlert().details().get(0)).contains("Fake cause for CCC");
    }

    private static OperationsAlert seriousAlert() {
        List<OperationsAlert> serious = new ArrayList<>();
        for (OperationsAlert alert : delivered) {
            if (alert.kind() == OperationsAlert.Kind.SERIOUS_BREAKS) {
                serious.add(alert);
            }
        }
        assertThat(serious).hasSize(1);
        return serious.get(0);
    }

    /** One symbol settles; three others were traded after the file, largest last. */
    private void runWithThreeSeriousBreaks(String date) throws Exception {
        trade(date, "MSFT", "1.00000000");
        generateSettlement(date, "");
        trade(date, "AAA", "1.00000000");
        trade(date, "BBB", "2.00000000");
        trade(date, "CCC", "3.00000000");
        runReconciliation(date);
    }

}
