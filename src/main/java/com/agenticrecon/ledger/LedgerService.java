package com.agenticrecon.ledger;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Writes inbound fills into the internal ledger. This is the only path into
 * trade_records.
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

    private final TradeRecordRepository tradeRecordRepository;
    private final TradingCalendar calendar;
    private final ProfileService profileService;

    public RecordResult record(TradeEvent event) {
        calendar.requireBusinessDay(event.tradeDate());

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

        log.debug("Fill recorded: fillId={} symbol={} shares={}",
                record.getFillId(), record.getSymbol(), record.getShares());
        return RecordResult.RECORDED;
    }

}
