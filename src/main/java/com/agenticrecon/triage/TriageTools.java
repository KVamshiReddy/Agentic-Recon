package com.agenticrecon.triage;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.audit.AuditService;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.common.Decimals;
import com.agenticrecon.fix.FixFinder;
import com.agenticrecon.fix.ProposedFix;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What the triage agent may look at, as tools it can call. One instance per
 * triage, fixed to one break.
 *
 * Safety comes from what is NOT here:
 * - Every tool is read-only. Writing the note and escalating is done by
 *   BreakTriageService, after the agent has answered.
 * - No tool takes an id, a symbol, a date or a company from the model. Each one
 *   reads only this break's company, symbol and trade date, so whatever the
 *   model asks for, it can't see another company's data. Only checkedFixes looks
 *   further, at the same symbol a few trading days either side, and returns just
 *   the fixes it could prove.
 * - Only what the triage needs leaves the app: no client user ids, no company
 *   name, no people's usernames (the audit trail says "a person" instead).
 */
public class TriageTools {

    /** Fills listed one by one; the totals always cover every fill read. */
    static final int MAX_FILLS_LISTED = 50;
    /** Fills read at most, for an unusually busy symbol. */
    static final int MAX_FILLS_READ = 2000;
    static final int MAX_AUDIT_DETAIL = 300;

    private final Break brk;
    private final ReconciliationProfile profile;
    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final BreakRepository breakRepository;
    private final AuditService auditService;
    private final FixFinder fixFinder;

    public TriageTools(Break brk, ReconciliationProfile profile, TradeRecordRepository tradeRecordRepository,
                       SettlementRecordRepository settlementRecordRepository, BreakRepository breakRepository,
                       AuditService auditService, FixFinder fixFinder) {
        this.brk = brk;
        this.profile = profile;
        this.tradeRecordRepository = tradeRecordRepository;
        this.settlementRecordRepository = settlementRecordRepository;
        this.breakRepository = breakRepository;
        this.auditService = auditService;
        this.fixFinder = fixFinder;
    }

    // ------------------------------------------------------------------ tools

    public record Fill(String fillId, String side, String shares, String price, String notional,
                       LocalDateTime recordedAt, boolean cancelled, String cancelReason) {
    }

    public record LedgerFills(
            int fillCount,
            int cancelledFillCount,
            String ledgerTotal,
            String ledgerTotalRoundedOnceToSettlementPrecision,
            String totalIfEachFillIsRoundedSeparately,
            boolean settledEqualsTotalRoundedOnce,
            boolean settledEqualsTotalIfEachFillIsRoundedSeparately,
            List<String> possibleDuplicateFillIds,
            boolean onlyFirstFillsListed,
            List<Fill> fills
    ) {
    }

    @Tool(description = "The ledger fills (our own trade records) behind this break's symbol on its trade date, "
            + "with totals worked out for you: the ledger total, that total rounded once to the clearing "
            + "house's precision, the total if each fill is rounded separately first, whether the settled "
            + "shares equal either of those, and fills that look like duplicates (same side, shares and price). "
            + "Sells count as minus. Cancelled fills are listed but left out of every total.")
    public LedgerFills ledgerFills() {
        Page<TradeRecord> page = tradeRecordRepository.findByCompanyIdAndTradeDateAndSymbol(
                brk.getCompanyId(), brk.getTradeDate(), brk.getSymbol(),
                PageRequest.of(0, MAX_FILLS_READ, Sort.by("id")));
        List<TradeRecord> fills = page.getContent();
        FillFigures figures = FillFigures.of(fills, profile.getSettlementScale(), profile.getSettlementRounding());

        List<Fill> listed = new ArrayList<>();
        int cancelled = 0;
        for (TradeRecord fill : fills) {
            if (fill.isCancelled()) {
                cancelled++;
            }
            if (listed.size() >= MAX_FILLS_LISTED) {
                continue;
            }
            listed.add(new Fill(fill.getFillId(), fill.getSide().name(), ledger(fill.getShares()),
                    plain(fill.getPrice()), plain(fill.getNotional()), fill.getCreatedAt(), fill.isCancelled(),
                    fill.getCancelReason()));
        }

        BigDecimal settledShares = brk.getSettlementPosition();
        boolean equalsRoundedOnce = settledShares != null
                && settledShares.compareTo(figures.totalRoundedOnce()) == 0;
        boolean equalsEachFillRounded = settledShares != null
                && settledShares.compareTo(figures.totalIfEachFillRounded()) == 0;

        return new LedgerFills(
                fills.size() - cancelled,
                cancelled,
                ledger(figures.ledgerTotal()),
                settled(figures.totalRoundedOnce()),
                settled(figures.totalIfEachFillRounded()),
                equalsRoundedOnce,
                equalsEachFillRounded,
                figures.possibleDuplicateFillIds(),
                fills.size() > listed.size(),
                listed);
    }

    public record Settlement(
            boolean settlementLoadedForTradeDate,
            long symbolsSettledForTradeDate,
            boolean symbolInSettlement,
            String settledShares,
            LocalDate settlementDate,
            String source
    ) {
    }

    @Tool(description = "What the clearing house settled for this break's symbol and trade date, whether a "
            + "settlement was loaded for that date at all, how many symbols it covers, and where it came "
            + "from (FILE: an uploaded file, SIMULATED: generated for testing).")
    public Settlement settlement() {
        long symbolsSettled = settlementRecordRepository.countByCompanyIdAndTradeDate(
                brk.getCompanyId(), brk.getTradeDate());
        Optional<SettlementRecord> record = settlementRecordRepository.findByCompanyIdAndTradeDateAndSymbol(
                brk.getCompanyId(), brk.getTradeDate(), brk.getSymbol());
        if (record.isEmpty()) {
            return new Settlement(symbolsSettled > 0, symbolsSettled, false, null, null, null);
        }
        SettlementRecord r = record.get();
        return new Settlement(true, symbolsSettled, true, settled(r.getSettledShares()), r.getSettlementDate(),
                r.getSource().name());
    }

    @Tool(description = "Changes to our ledger that the app has already proven would clear this break: "
            + "CANCEL_DUPLICATE (a fill recorded twice) or MOVE_TRADE_DATE (a fill booked on the wrong trade "
            + "date). Empty when no such change explains the break. A person approves them; you can't.")
    public List<ProposedFix> checkedFixes() {
        return fixFinder.find(brk, profile);
    }

    public record PastBreak(LocalDate tradeDate, String category, String status, String difference) {
    }

    @Tool(description = "This symbol's breaks on earlier trade dates (up to 10, newest first), to tell a "
            + "one-off from a pattern.")
    public List<PastBreak> earlierBreaksForSymbol() {
        List<Break> earlier = breakRepository.findTop10ByCompanyIdAndSymbolAndTradeDateBeforeOrderByTradeDateDescIdDesc(
                brk.getCompanyId(), brk.getSymbol(), brk.getTradeDate());
        List<PastBreak> result = new ArrayList<>();
        for (Break b : earlier) {
            result.add(new PastBreak(b.getTradeDate(), b.getCategory().name(), b.getStatus().name(),
                    Decimals.format(b.getDifference(), profile.compareScale())));
        }
        return result;
    }

    public record AuditEntry(LocalDateTime at, String action, String by, String detail) {
    }

    @Tool(description = "This break's history so far: when it was detected, status changes and notes, "
            + "oldest first.")
    public List<AuditEntry> history() {
        List<AuditLog> trail = auditService.trail(brk.getCompanyId(), AuditService.ENTITY_BREAK, brk.getBreakId());
        List<AuditEntry> result = new ArrayList<>();
        for (AuditLog entry : trail) {
            result.add(new AuditEntry(entry.getCreatedAt(), entry.getAction(), kindOfActor(entry.getActor()),
                    shorten(entry.getDetail())));
        }
        return result;
    }

    // ---------------------------------------------------------------- helpers

    /** Who did it, without saying which person: their username stays in the app. */
    static String kindOfActor(String actor) {
        if (actor == null) {
            return "unknown";
        }
        if (actor.equals(AuditService.SYSTEM_ACTOR)) {
            return "system";
        }
        if (actor.startsWith(BreakTriageService.ACTOR_PREFIX)) {
            return "AI triage";
        }
        if (actor.startsWith("apikey:")) {
            return "a program (API key)";
        }
        return "a person";
    }

    private static String shorten(String detail) {
        if (detail == null || detail.length() <= MAX_AUDIT_DETAIL) {
            return detail;
        }
        return detail.substring(0, MAX_AUDIT_DETAIL) + "…";
    }

    private String ledger(BigDecimal value) {
        return Decimals.format(value, profile.getLedgerScale());
    }

    private String settled(BigDecimal value) {
        return Decimals.format(value, profile.getSettlementScale());
    }

    private static String plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.stripTrailingZeros().toPlainString();
    }

}
