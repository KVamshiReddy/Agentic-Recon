package com.agenticrecon.fix;

import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakClassifier;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Works out which changes to the ledger would clear a break. Plain arithmetic,
 * no AI: the AI triage is shown these fixes and explains them, but can't
 * invent one. It only reads.
 *
 * A fix is proposed only when the figures prove it:
 * - a duplicate: another fill of the same client has the same side, shares and
 *   price, and cancelling the later one clears the break;
 * - a wrong trade date: taking the fill off one date and adding it to another
 *   clears an open break for the symbol on both dates.
 *
 * Nothing is proposed when the ledger or the settlement has changed since the
 * break was found: a new run must look first.
 */
@Component
@RequiredArgsConstructor
public class FixFinder {

    /** How many trading days away a misdated fill is looked for. */
    private static final int NEARBY_TRADING_DAYS = 3;
    /** A symbol with more fills than this on one date is left to a person. */
    private static final int MAX_FILLS = 2000;
    private static final int MAX_PROPOSALS = 5;

    private final BreakRepository breakRepository;
    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final BreakClassifier classifier;
    private final TradingCalendar calendar;

    public List<ProposedFix> find(Break brk, ReconciliationProfile profile) {
        List<ProposedFix> fixes = new ArrayList<>();
        if (!brk.getStatus().isOpen() || brk.getCategory() == BreakCategory.ROUNDING) {
            return fixes;
        }
        List<TradeRecord> fills = activeFills(brk);
        if (fills == null) {
            return fixes;
        }
        addDuplicates(fixes, brk, fills, profile);
        addMoves(fixes, brk, fills, profile);
        if (fixes.size() > MAX_PROPOSALS) {
            return new ArrayList<>(fixes.subList(0, MAX_PROPOSALS));
        }
        return fixes;
    }

    private void addDuplicates(List<ProposedFix> fixes, Break brk, List<TradeRecord> fills,
                               ReconciliationProfile profile) {
        // Fills are in the order they were recorded. The last copy of each is the one to cancel.
        for (int i = 0; i < fills.size(); i++) {
            TradeRecord copy = fills.get(i);
            TradeRecord original = null;
            boolean hasLaterCopy = false;
            for (int k = 0; k < fills.size(); k++) {
                if (k == i || !sameTrade(fills.get(k), copy)) {
                    continue;
                }
                if (k > i) {
                    hasLaterCopy = true;
                } else if (original == null) {
                    original = fills.get(k);
                }
            }
            if (original == null || hasLaterCopy) {
                continue;
            }
            if (clears(brk, copy, false, fills.size(), profile)) {
                fixes.add(new ProposedFix(FixKind.CANCEL_DUPLICATE, copy.getFillId(), copy.getTradeDate(), null,
                        "Fill " + copy.getFillId() + " looks like a second copy of " + original.getFillId()
                                + ": same client, side, shares and price. Cancelling it clears the break."));
            }
        }
    }

    /** The misdated fill may be on this break's date, or on the other break's. */
    private void addMoves(List<ProposedFix> fixes, Break brk, List<TradeRecord> fills,
                          ReconciliationProfile profile) {
        LocalDate from = brk.getTradeDate();
        LocalDate to = brk.getTradeDate();
        for (int i = 0; i < NEARBY_TRADING_DAYS; i++) {
            from = calendar.previousTradingDay(from);
            to = calendar.nextTradingDay(to);
        }
        List<Break> nearby = breakRepository.findByCompanyIdAndSymbolAndStatusInAndTradeDateBetweenOrderByIdAsc(
                brk.getCompanyId(), brk.getSymbol(), BreakStatus.OPEN, from, to);
        for (Break other : nearby) {
            if (other.getTradeDate().equals(brk.getTradeDate())) {
                continue;
            }
            List<TradeRecord> otherFills = activeFills(other);
            if (otherFills == null) {
                continue;
            }
            addMovesBetween(fixes, brk, fills, other, otherFills, profile);
            addMovesBetween(fixes, other, otherFills, brk, fills, profile);
        }
    }

    private void addMovesBetween(List<ProposedFix> fixes, Break from, List<TradeRecord> fromFills,
                                 Break to, List<TradeRecord> toFills, ReconciliationProfile profile) {
        for (TradeRecord fill : fromFills) {
            if (!clears(from, fill, false, fromFills.size(), profile)
                    || !clears(to, fill, true, toFills.size(), profile)) {
                continue;
            }
            // The fill keeps its id on the right date, so it must not have been recorded there before.
            if (tradeRecordRepository.existsByCompanyIdAndFillIdAndTradeDate(
                    fill.getCompanyId(), fill.getFillId(), to.getTradeDate())) {
                continue;
            }
            fixes.add(new ProposedFix(FixKind.MOVE_TRADE_DATE, fill.getFillId(), from.getTradeDate(),
                    to.getTradeDate(), "Fill " + fill.getFillId() + " is booked on " + from.getTradeDate()
                    + ", but the clearing house settled it with " + to.getTradeDate()
                    + ". Moving it clears the break on both dates."));
        }
    }

    /**
     * Whether adding this fill to, or taking it off, the break's date leaves the
     * two sides equal, or within the rounding tolerance. The fill must also
     * account for most of the gap: a tiny fill can bring a gap just under the
     * tolerance without having caused it.
     */
    private boolean clears(Break brk, TradeRecord fill, boolean add, int fillCount, ReconciliationProfile profile) {
        BigDecimal ledger = orZero(brk.getInternalPosition());
        int fillsAfter;
        if (add) {
            ledger = ledger.add(fill.signedShares());
            fillsAfter = fillCount + 1;
        } else {
            ledger = ledger.subtract(fill.signedShares());
            fillsAfter = fillCount - 1;
        }
        // With no fills left, the symbol is absent from the ledger, not at zero.
        if (fillsAfter == 0) {
            ledger = null;
        }
        BigDecimal settled = brk.getSettlementPosition();
        if (ledger == null && settled == null) {
            return true;
        }
        Optional<BreakClassifier.Classification> after = classifier.classify(ledger, settled, profile);
        if (after.isEmpty()) {
            return true;
        }
        BigDecimal remaining = after.get().difference().abs();
        return after.get().category() == BreakCategory.ROUNDING
                && remaining.multiply(BigDecimal.TWO).compareTo(fill.getShares()) < 0;
    }

    /**
     * The fills that count on the break's date, in the order they were
     * recorded. Null when they, or the settlement, no longer add up to what the
     * break shows.
     */
    private List<TradeRecord> activeFills(Break brk) {
        Page<TradeRecord> page = tradeRecordRepository.findByCompanyIdAndTradeDateAndSymbol(brk.getCompanyId(),
                brk.getTradeDate(), brk.getSymbol(), PageRequest.of(0, MAX_FILLS, Sort.by("id")));
        if (page.hasNext()) {
            return null;
        }
        List<TradeRecord> active = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (TradeRecord fill : page.getContent()) {
            if (!fill.isCancelled()) {
                active.add(fill);
                total = total.add(fill.signedShares());
            }
        }
        BigDecimal settled = null;
        Optional<SettlementRecord> record = settlementRecordRepository.findByCompanyIdAndTradeDateAndSymbol(
                brk.getCompanyId(), brk.getTradeDate(), brk.getSymbol());
        if (record.isPresent()) {
            settled = record.get().getSettledShares();
        }
        if (total.compareTo(orZero(brk.getInternalPosition())) != 0
                || orZero(settled).compareTo(orZero(brk.getSettlementPosition())) != 0) {
            return null;
        }
        return active;
    }

    private static boolean sameTrade(TradeRecord a, TradeRecord b) {
        return a.getUserId().equals(b.getUserId())
                && a.getSide() == b.getSide()
                && a.getShares().compareTo(b.getShares()) == 0
                && a.getPrice().compareTo(b.getPrice()) == 0;
    }

    private static BigDecimal orZero(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value;
    }

}
