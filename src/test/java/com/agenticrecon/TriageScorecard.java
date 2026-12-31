package com.agenticrecon;

import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.fix.FixFinder;
import com.agenticrecon.fix.FixKind;
import com.agenticrecon.fix.ProposedFix;
import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.TradeEvent;
import com.agenticrecon.ledger.TradeSide;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import com.agenticrecon.settlement.SettlementSource;
import com.agenticrecon.triage.BreakTriager;
import com.agenticrecon.triage.TriageFailedException;
import com.agenticrecon.triage.TriageFinding;
import com.agenticrecon.triage.TriageFinding.Cause;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How often is the AI triage right? Plants 30 breaks with known causes, lets
 * the real engine find them, asks the REAL model about each one, and writes
 * docs/SCORECARD.md, good or bad.
 *
 * Not part of the normal build (its name doesn't end in Test): it needs AWS
 * credentials and each run costs a little. Run it after changing the prompt,
 * the tools or the model:
 *
 *   .\mvnw.cmd test "-Dtest=TriageScorecard"
 *
 * Don't adjust the prompt to a single failing case here: then the score only
 * says how well the prompt remembers this list.
 */
@SpringBootTest(properties = {"test.database=scorecard", "spring.ai.model.chat=bedrock-converse"})
@Import(TestcontainersConfiguration.class)
class TriageScorecard extends ApiTestSupport {

    private static final LocalDate MON = LocalDate.parse("2026-10-19");
    private static final LocalDate TUE = LocalDate.parse("2026-10-20");
    private static final LocalDate WED = LocalDate.parse("2026-10-21");

    /**
     * @param escalate whether it should be escalated, or null when either is reasonable
     */
    private record Case(String name, String symbol, LocalDate date, Cause cause, Boolean escalate) {
    }

    @Autowired
    private LedgerService ledgerService;
    @Autowired
    private SettlementRecordRepository settlementRecordRepository;
    @Autowired
    private CompanyRepository companyRepository;
    @Autowired
    private ProfileService profileService;
    @Autowired
    private BreakRepository breakRepository;
    @Autowired
    private BreakTriager triager;
    @Autowired
    private FixFinder fixFinder;
    @Autowired
    private TradingCalendar calendar;
    @Value("${spring.ai.bedrock.converse.chat.options.model}")
    private String model;

    private final List<Case> cases = new ArrayList<>();
    private Long companyId;
    private int fillNumber;

    @Test
    void score() throws Exception {
        companyId = companyRepository.findByCode(COMPANY).orElseThrow().getId();
        rounding();
        duplicates();
        wrongDates();
        missingFills();
        notSettled();
        unexplained();
        assertThat(cases).hasSize(30);
        for (LocalDate date : List.of(MON, TUE, WED)) {
            runReconciliation(date.toString());
        }

        ReconciliationProfile profile = profileService.current(companyId);
        checkTheCasesAreWhatTheySay(profile);

        StringBuilder rows = new StringBuilder();
        int[] right = new int[Cause.values().length];
        int[] total = new int[Cause.values().length];
        int causesRight = 0;
        int escalationsRight = 0;
        int escalationsScored = 0;
        int failed = 0;
        List<Long> millis = new ArrayList<>();
        for (Case c : cases) {
            total[c.cause().ordinal()]++;
            if (c.escalate() != null) {
                escalationsScored++;
            }
            long started = System.nanoTime();
            TriageFinding finding = null;
            try {
                finding = triager.investigate(breakOf(c), profile);
            } catch (TriageFailedException e) {
                failed++;
            }
            millis.add((System.nanoTime() - started) / 1_000_000);

            String answered = "no usable answer";
            String causeMark = "✗";
            String escalateMark = c.escalate() == null ? "–" : "✗";
            if (finding != null) {
                answered = finding.cause().name();
                if (finding.cause() == c.cause()) {
                    causeMark = "✓";
                    causesRight++;
                    right[c.cause().ordinal()]++;
                }
                if (c.escalate() != null && c.escalate() == finding.escalate()) {
                    escalateMark = "✓";
                    escalationsRight++;
                }
            }
            rows.append("| ").append(c.name()).append(" | ").append(c.cause()).append(" | ").append(answered)
                    .append(" | ").append(causeMark).append(" | ").append(escalateMark).append(" |\n");
        }
        // Every call failing means no credentials or no network, not a bad agent.
        assertThat(failed).as("calls without a usable answer").isLessThan(cases.size());
        Collections.sort(millis);

        StringBuilder report = new StringBuilder();
        report.append("# AI triage scorecard\n\n")
                .append("Written by `TriageScorecard` on ").append(LocalDate.now()).append(", model `").append(model)
                .append("`. One run; the answers can vary a little between runs.\n\n")
                .append("- **Right cause: ").append(causesRight).append(" of ").append(cases.size()).append("**\n")
                .append("- Right about escalating: ").append(escalationsRight).append(" of ").append(escalationsScored)
                .append(" (only cases with one sensible answer are counted)\n")
                .append("- No usable answer: ").append(failed).append("\n")
                .append("- Time per break: median ").append(millis.get(millis.size() / 2) / 1000.0)
                .append(" s, slowest ").append(millis.get(millis.size() - 1) / 1000.0).append(" s\n\n")
                .append("The breaks are made up, with one planted cause each, so this measures clear-cut cases, not ")
                .append("messy real ones. For duplicates and wrong dates the app itself proves the fix and hands it ")
                .append("to the AI (`checkedFixes`), so those rows test whether the AI uses it.\n\n")
                .append("| Cause | Right |\n|---|---|\n");
        for (Cause cause : Cause.values()) {
            report.append("| ").append(cause).append(" | ").append(right[cause.ordinal()]).append(" of ")
                    .append(total[cause.ordinal()]).append(" |\n");
        }
        report.append("\n| Case | Planted cause | AI said | Cause | Escalation |\n|---|---|---|:-:|:-:|\n").append(rows);
        Files.writeString(Path.of("docs", "SCORECARD.md"), report.toString());
    }

    // --- the cases ---

    private void rounding() {
        settleEachFillRounded("RNDA", MON, "0", "0.3348", "0.2247", "0.4449");
        add("Three fills rounded one by one", "RNDA", MON, Cause.SETTLEMENT_ROUNDING, false);

        settleEachFillRounded("RNDB", MON, "0", "0.1141", "0.2142", "0.3143", "0.4144", "0.5141", "0.6142",
                "0.7143", "0.8144", "0.9141", "1.0142", "1.1143", "1.2144");
        add("Twelve fills rounded one by one", "RNDB", MON, Cause.SETTLEMENT_ROUNDING, false);

        String[] many = new String[30];
        for (int i = 0; i < many.length; i++) {
            many[i] = new BigDecimal(i + 1).movePointLeft(1).add(new BigDecimal("0.0045")).toPlainString();
        }
        settleEachFillRounded("RNDC", TUE, "0", many);
        add("Thirty fills, the rounding adds up to a critical break", "RNDC", TUE, Cause.SETTLEMENT_ROUNDING, false);

        settleEachFillRounded("RNDD", TUE, "0", "2.5548", "-1.2251", "0.3347", "-0.1152");
        add("Buys and sells rounded one by one", "RNDD", TUE, Cause.SETTLEMENT_ROUNDING, false);

        fill("RNDE", WED, "client_2", "0.1249", "100");
        settleEachFillRounded("RNDE", WED, "0.12", "0.1249", "0.3344", "0.7744");
        add("Rounding, with look-alike fills of two clients", "RNDE", WED, Cause.SETTLEMENT_ROUNDING, false);
    }

    private void duplicates() {
        fills("DUPA", MON, "2.5", "2.5");
        settle("DUPA", MON, "2.50");
        add("One fill recorded twice", "DUPA", MON, Cause.DUPLICATE_FILL, null);

        fills("DUPB", MON, "1.1", "0.35", "4.2", "0.35", "2.75", "3.3");
        settle("DUPB", MON, "11.70");
        add("A small duplicate among six fills", "DUPB", MON, Cause.DUPLICATE_FILL, null);

        fills("DUPC", TUE, "5", "-1.5", "-1.5");
        settle("DUPC", TUE, "3.50");
        add("A sell recorded twice", "DUPC", TUE, Cause.DUPLICATE_FILL, null);

        String cancelled = fill("DUPD", TUE, "client_1", "7", "100");
        ledgerService.cancel(companyId, cancelled, TUE, "wrong client", "alice");
        fills("DUPD", TUE, "1.25", "3", "1.25");
        settle("DUPD", TUE, "4.25");
        add("A duplicate next to a cancelled fill", "DUPD", TUE, Cause.DUPLICATE_FILL, null);

        fills("DUPE", WED, "0.06", "8.4", "0.06");
        settle("DUPE", WED, "8.46");
        add("A duplicate too small to be critical", "DUPE", WED, Cause.DUPLICATE_FILL, null);
    }

    private void wrongDates() {
        fills("DTEA", MON, "3");
        settle("DTEA", TUE, "3.00");
        add("Booked a day early, seen from the wrong date", "DTEA", MON, Cause.WRONG_TRADE_DATE, null);

        fills("DTEB", WED, "4.5");
        settle("DTEB", TUE, "4.50");
        add("Booked a day late, seen from the right date", "DTEB", TUE, Cause.WRONG_TRADE_DATE, null);

        fills("DTEC", MON, "1.2", "6.6", "0.8");
        settle("DTEC", MON, "2.00");
        fills("DTEC", WED, "2.2");
        settle("DTEC", WED, "8.80");
        add("Two days early, among other fills", "DTEC", MON, Cause.WRONG_TRADE_DATE, null);

        fills("DTED", TUE, "5", "-2");
        settle("DTED", TUE, "5.00");
        fills("DTED", WED, "9");
        settle("DTED", WED, "7.00");
        add("A sell on the wrong date", "DTED", TUE, Cause.WRONG_TRADE_DATE, null);

        fills("DTEE", TUE, "3.1", "3.1", "0.7");
        settle("DTEE", TUE, "6.20");
        fills("DTEE", WED, "1");
        settle("DTEE", WED, "1.70");
        add("A wrong date, with look-alike fills", "DTEE", TUE, Cause.WRONG_TRADE_DATE, null);
    }

    private void missingFills() {
        settle("LOSA", MON, "12.00");
        add("Settled, but no fills at all", "LOSA", MON, Cause.MISSING_FILL, true);

        fills("LOSB", MON, "2", "3.5");
        settle("LOSB", MON, "9.25");
        add("One of three fills never arrived", "LOSB", MON, Cause.MISSING_FILL, true);

        fills("LOSC", TUE, "1.1", "1.1");
        settle("LOSC", TUE, "4.00");
        add("A lost fill, with look-alike fills", "LOSC", TUE, Cause.MISSING_FILL, true);

        settle("LOSD", WED, "0.02");
        add("A tiny settled position without fills", "LOSD", WED, Cause.MISSING_FILL, true);

        fills("LOSE", WED, "10", "20", "30");
        settle("LOSE", WED, "310.00");
        add("A large lost fill", "LOSE", WED, Cause.MISSING_FILL, true);
    }

    private void notSettled() {
        fills("NOSA", MON, "4");
        add("One fill, nothing settled", "NOSA", MON, Cause.NOT_SETTLED, true);

        fills("NOSB", MON, "1.5", "2.25", "0.75", "3");
        add("Four fills, nothing settled", "NOSB", MON, Cause.NOT_SETTLED, true);

        fills("NOSC", TUE, "-6");
        add("A sell, nothing settled", "NOSC", TUE, Cause.NOT_SETTLED, true);

        fills("NOSD", TUE, "2", "2");
        add("Look-alike fills, nothing settled", "NOSD", TUE, Cause.NOT_SETTLED, true);

        fills("NOSE", WED, "0.0312");
        add("A tiny position, nothing settled", "NOSE", WED, Cause.NOT_SETTLED, true);
    }

    private void unexplained() {
        fills("UNKA", MON, "2.1", "3.27");
        settle("UNKA", MON, "3.10");
        add("Settled less than recorded, no fill matches", "UNKA", MON, Cause.UNKNOWN, true);

        fills("UNKB", MON, "4", "4", "6");
        settle("UNKB", MON, "9.00");
        add("Look-alike fills that don't close the gap", "UNKB", MON, Cause.UNKNOWN, true);

        fills("UNKC", TUE, "8");
        settle("UNKC", TUE, "4.00");
        add("Exactly half settled", "UNKC", TUE, Cause.UNKNOWN, true);

        fills("UNKD", TUE, "15", "25", "-3");
        settle("UNKD", TUE, "20.50");
        add("A large shortfall with buys and sells", "UNKD", TUE, Cause.UNKNOWN, true);

        fills("UNKE", WED, "50.5", "70.2");
        settle("UNKE", WED, "120.20");
        add("Half a share short on a large position", "UNKE", WED, Cause.UNKNOWN, true);
    }

    // --- helpers ---

    /** The planted fix is provable where there is one, and nowhere else. */
    private void checkTheCasesAreWhatTheySay(ReconciliationProfile profile) {
        for (Case c : cases) {
            List<ProposedFix> fixes = fixFinder.find(breakOf(c), profile);
            if (c.cause() == Cause.DUPLICATE_FILL) {
                assertThat(fixes).as(c.name()).hasSize(1);
                assertThat(fixes.get(0).kind()).as(c.name()).isEqualTo(FixKind.CANCEL_DUPLICATE);
            } else if (c.cause() == Cause.WRONG_TRADE_DATE) {
                assertThat(fixes).as(c.name()).hasSize(1);
                assertThat(fixes.get(0).kind()).as(c.name()).isEqualTo(FixKind.MOVE_TRADE_DATE);
            } else {
                assertThat(fixes).as(c.name()).isEmpty();
            }
        }
    }

    private void add(String name, String symbol, LocalDate date, Cause cause, Boolean escalate) {
        cases.add(new Case(name, symbol, date, cause, escalate));
    }

    private Break breakOf(Case c) {
        List<Break> found = breakRepository.findByCompanyIdAndSymbolAndStatusInAndTradeDateBetweenOrderByIdAsc(
                companyId, c.symbol(), BreakStatus.OPEN, c.date(), c.date());
        assertThat(found).as(c.name()).hasSize(1);
        return found.get(0);
    }

    /** Fills of one client; a minus sign means a sell. */
    private void fills(String symbol, LocalDate date, String... shares) {
        for (String s : shares) {
            fill(symbol, date, "client_1", s, "100");
        }
    }

    private String fill(String symbol, LocalDate date, String client, String signedShares, String price) {
        BigDecimal signed = new BigDecimal(signedShares);
        TradeSide side = signed.signum() < 0 ? TradeSide.SELL : TradeSide.BUY;
        BigDecimal shares = signed.abs();
        // Numbered, so an id gives nothing away.
        fillNumber++;
        String fillId = "F" + (1000 + fillNumber);
        ledgerService.record(new TradeEvent(companyId, fillId, client, symbol, side, shares,
                new BigDecimal(price), shares.multiply(new BigDecimal(price)), date));
        return fillId;
    }

    /**
     * Records the fills, then settles each one rounded on its own.
     *
     * @param others what fills recorded before come to, already rounded
     */
    private void settleEachFillRounded(String symbol, LocalDate date, String others, String... shares) {
        BigDecimal settled = new BigDecimal(others);
        for (String s : shares) {
            fill(symbol, date, "client_1", s, "100");
            settled = settled.add(new BigDecimal(s).setScale(2, RoundingMode.HALF_UP));
        }
        settle(symbol, date, settled.toPlainString());
    }

    private void settle(String symbol, LocalDate date, String shares) {
        settlementRecordRepository.save(SettlementRecord.builder()
                .companyId(companyId)
                .tradeDate(date)
                .settlementDate(calendar.settlementDateFor(date))
                .symbol(symbol)
                .settledShares(new BigDecimal(shares))
                .source(SettlementSource.FILE)
                .createdAt(calendar.now())
                .build());
    }

}
