package com.agenticrecon.ledger;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes inbound fills into the internal ledger.
 *
 * This is the only path into trade_records, which is what makes the
 * idempotency check meaningful: replaying the same fill — from a retried
 * HTTP call today, or a redelivered message once a broker sits in front of
 * this — must not double-count the position.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LedgerService {

    private final TradeRecordRepository tradeRecordRepository;

    @Transactional
    public boolean processTradeEvent(TradeEvent event) {

        boolean alreadyExists = tradeRecordRepository
                .existsByFillIdAndTradeDate(event.getFillId(), event.getTradeDate());

        if (alreadyExists) {
            log.warn("Duplicate fill — skipping: fillId={} date={}",
                    event.getFillId(), event.getTradeDate());
            return false;
        }

        TradeRecord record = TradeRecord.builder()
                .fillId(event.getFillId())
                .userId(event.getUserId())
                .symbol(event.getSymbol())
                .shares(event.getShares())
                .price(event.getPrice())
                .notional(event.getNotional())
                .tradeDate(event.getTradeDate())
                .build();

        tradeRecordRepository.save(record);

        log.info("Fill written to ledger: fillId={} symbol={} shares={} userId={}",
                record.getFillId(), record.getSymbol(),
                record.getShares(), record.getUserId());

        return true;
    }

}
