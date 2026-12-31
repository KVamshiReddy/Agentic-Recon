package com.agenticrecon.fix;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakService;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.TradeEvent;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.reconciliation.ReconciliationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Makes a fix a person approved, then reconciles the dates it touched, so the
 * result is the engine's own finding and not an assumption.
 *
 * The fix is worked out again at approval. If the ledger, the settlement or the
 * break changed since the person saw it, it is refused.
 *
 * The ledger change is one transaction: a moved fill is never cancelled without
 * being recorded on its new date. The runs come after it, each with a
 * transaction of its own, because a failed run must not undo the fix.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FixService {

    private final FixFinder finder;
    private final BreakService breakService;
    private final BreakRepository breakRepository;
    private final ProfileService profileService;
    private final LedgerService ledgerService;
    private final TradeRecordRepository tradeRecordRepository;
    private final ReconciliationService reconciliationService;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;

    public List<ProposedFix> proposed(Long companyId, String breakId) {
        return finder.find(breakService.get(companyId, breakId), profileService.current(companyId));
    }

    public FixResult apply(Long companyId, String breakId, FixRequest request, String actor) {
        Break brk = breakService.get(companyId, breakId);
        ProposedFix fix = null;
        for (ProposedFix proposed : proposed(companyId, breakId)) {
            if (proposed.kind() == request.kind()
                    && proposed.fillId().equals(request.fillId())
                    && proposed.tradeDate().equals(request.tradeDate())
                    && Objects.equals(proposed.moveTo(), request.moveTo())) {
                fix = proposed;
            }
        }
        if (fix == null) {
            throw new ConflictException("This fix no longer matches the figures, so nothing was changed. "
                    + "Reconcile the date again and look at the new result.");
        }

        ProposedFix approved = fix;
        transactionTemplate.executeWithoutResult(status -> change(brk, approved, actor));
        log.info("Fix {} of fill {} approved by {} for break {}", fix.kind(), fix.fillId(), actor, breakId);

        List<LocalDate> dates = new ArrayList<>();
        dates.add(fix.tradeDate());
        if (fix.moveTo() != null) {
            dates.add(fix.moveTo());
        }
        boolean reconciled = true;
        for (LocalDate date : dates) {
            try {
                reconciliationService.execute(companyId, date);
            } catch (RuntimeException e) {
                // The fix stands. The failed run is recorded and reported like any other.
                log.warn("Rerun of {} after a fix did not finish: {}", date, e.toString());
                reconciled = false;
            }
        }
        boolean cleared = reconciled && !hasOpenBreak(companyId, brk.getSymbol(), dates);
        return new FixResult(fix, brk.getSymbol(), reconciled, cleared);
    }

    private void change(Break brk, ProposedFix fix, String actor) {
        Long companyId = brk.getCompanyId();
        TradeRecord fill = tradeRecordRepository.findByCompanyIdAndFillIdAndTradeDate(
                companyId, fix.fillId(), fix.tradeDate()).orElseThrow();

        LedgerService.CancelResult cancelled = ledgerService.cancel(companyId, fix.fillId(), fix.tradeDate(),
                "Fix approved for " + brk.getBreakId() + ": " + fix.kind(), actor);
        if (cancelled != LedgerService.CancelResult.CANCELLED) {
            throw new ConflictException("Fill " + fix.fillId() + " was just cancelled by someone else");
        }
        if (fix.kind() == FixKind.MOVE_TRADE_DATE) {
            LedgerService.RecordResult recorded = ledgerService.record(new TradeEvent(companyId, fill.getFillId(),
                    fill.getUserId(), fill.getSymbol(), fill.getSide(), fill.getShares(), fill.getPrice(),
                    fill.getNotional(), fix.moveTo()));
            if (recorded != LedgerService.RecordResult.RECORDED) {
                throw new ConflictException("Fill " + fix.fillId() + " is already recorded on " + fix.moveTo());
            }
        }
        auditService.record(companyId, AuditService.ENTITY_BREAK, brk.getBreakId(), "FIX_APPROVED", actor,
                fix.explanation());
    }

    private boolean hasOpenBreak(Long companyId, String symbol, List<LocalDate> dates) {
        for (LocalDate date : dates) {
            if (!breakRepository.findByCompanyIdAndSymbolAndStatusInAndTradeDateBetweenOrderByIdAsc(
                    companyId, symbol, BreakStatus.OPEN, date, date).isEmpty()) {
                return true;
            }
        }
        return false;
    }

}
