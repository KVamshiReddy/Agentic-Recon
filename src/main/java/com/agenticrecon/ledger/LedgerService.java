package com.agenticrecon.ledger;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.NotFoundException;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Writes inbound fills into the internal ledger, and cancels them. This is the
 * only path into trade_records.
 *
 * Replaying a fill, whether from a retried HTTP call or a redelivered message,
 * must never double-count a position. The existence check handles the common
 * case cheaply; the unique constraint on (company_id, fill_id, trade_date) is the real
 * guarantee and catches two concurrent deliveries of the same fill.
 *
 * Deliberately not @Transactional: each save runs in its own transaction, so a
 * constraint violation can be caught here and reported as a duplicate instead of
 * poisoning an enclosing transaction.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LedgerService {

    public enum RecordResult { RECORDED, DUPLICATE }

    public enum CancelResult { CANCELLED, ALREADY_CANCELLED }

    private final TradeRecordRepository tradeRecordRepository;
    private final TradingCalendar calendar;
    private final ProfileService profileService;
    private final AuditService auditService;

    public RecordResult record(TradeEvent event) {
        calendar.requireTradingDay(event.tradeDate());

        ReconciliationProfile profile = profileService.current(event.companyId());
        int ledgerScale = profile.getLedgerScale();
        if (Decimals.decimalPlaces(event.shares()) > ledgerScale) {
            throw new BadRequestException("shares " + event.shares().toPlainString() + " has more than "
                    + ledgerScale + " decimal places, the ledger precision of profile " + profile.getCode());
        }

        if (tradeRecordRepository.existsByCompanyIdAndFillIdAndTradeDate(
                event.companyId(), event.fillId(), event.tradeDate())) {
            log.warn("Duplicate fill skipped: company={} fillId={} tradeDate={}",
                    event.companyId(), event.fillId(), event.tradeDate());
            return RecordResult.DUPLICATE;
        }

        TradeRecord record = TradeRecord.builder()
                .companyId(event.companyId())
                .fillId(event.fillId())
                .userId(event.userId())
                .symbol(event.symbol())
                .side(event.side())
                .shares(event.shares())
                .price(event.price())
                .notional(event.notional())
                .tradeDate(event.tradeDate())
                .createdAt(calendar.now())
                .build();

        try {
            tradeRecordRepository.saveAndFlush(record);
        } catch (DataIntegrityViolationException e) {
            if (tradeRecordRepository.existsByCompanyIdAndFillIdAndTradeDate(
                    event.companyId(), event.fillId(), event.tradeDate())) {
                log.warn("Duplicate fill skipped (concurrent delivery): fillId={}", event.fillId());
                return RecordResult.DUPLICATE;
            }
            throw e;
        }

        log.debug("Fill recorded: fillId={} {} symbol={} shares={}",
                record.getFillId(), record.getSide(), record.getSymbol(), record.getShares());
        return RecordResult.RECORDED;
    }

    /** Records a fill a person typed in, and who did it. */
    public RecordResult recordByHand(TradeEvent event, String actor) {
        RecordResult result = record(event);
        if (result == RecordResult.RECORDED) {
            auditService.record(event.companyId(), AuditService.ENTITY_TRADE, event.fillId(), "RECORDED", actor,
                    "trade date " + event.tradeDate() + ": " + event.side() + " " + event.shares().toPlainString()
                            + " " + event.symbol() + " at " + event.price().toPlainString());
        }
        return result;
    }

    /**
     * Cancels a fill: it stays in the ledger, marked with who, when and why, and
     * stops counting towards the position. A fill is cancelled at most once;
     * cancelling it again changes nothing (a redelivered cancel is safe).
     *
     * To correct a fill, cancel it and record the right one under a new fill id.
     * A trade date that was already reconciled needs a new run to see the change.
     */
    @Transactional
    public CancelResult cancel(Long companyId, String fillId, LocalDate tradeDate, String reason, String actor) {
        Optional<TradeRecord> found = tradeRecordRepository.findByCompanyIdAndFillIdAndTradeDate(
                companyId, fillId, tradeDate);
        if (found.isEmpty()) {
            throw new NotFoundException("No fill " + fillId + " on trade date " + tradeDate);
        }
        TradeRecord fill = found.get();

        int changed = tradeRecordRepository.cancel(fill.getId(), calendar.now(), actor, reason);
        if (changed == 0) {
            log.info("Fill already cancelled, nothing changed: company={} fillId={} tradeDate={}",
                    companyId, fillId, tradeDate);
            return CancelResult.ALREADY_CANCELLED;
        }

        auditService.record(companyId, AuditService.ENTITY_TRADE, fillId, "CANCELLED", actor,
                "trade date " + tradeDate + ": " + fill.getSide() + " " + fill.getShares().toPlainString()
                        + " " + fill.getSymbol() + ". Reason: " + reason);
        log.info("Fill cancelled: company={} fillId={} tradeDate={} by {}", companyId, fillId, tradeDate, actor);
        return CancelResult.CANCELLED;
    }

}
