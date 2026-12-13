package com.agenticrecon.ingest;

import com.agenticrecon.ledger.TradeEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/trades")
@RequiredArgsConstructor
@Slf4j
public class TradeController {

    private final TradeSimulator tradeSimulator;

    @PostMapping("/simulate")
    public ResponseEntity<TradeEvent> simulateTrade(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate tradeDate = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(tradeSimulator.simulateOne(tradeDate));
    }

    @PostMapping("/simulate/batch")
    public ResponseEntity<Map<String, Object>> simulateBatch(
            @RequestParam(defaultValue = "10") int count,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate tradeDate = date != null ? date : LocalDate.now();
        int written = tradeSimulator.simulateBatch(count, tradeDate);
        return ResponseEntity.ok(Map.of(
                "tradeDate", tradeDate,
                "fillsGenerated", written
        ));
    }

}
