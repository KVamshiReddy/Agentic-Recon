# AI triage scorecard

Written by `TriageScorecard` on 2026-12-31, model `qwen.qwen3-coder-next`. One run; the answers can vary a little between runs.

- **Right cause: 29 of 30**
- Right about escalating: 20 of 20 (only cases with one sensible answer are counted)
- No usable answer: 0
- Time per break: median 4.729 s, slowest 11.328 s

The breaks are made up, with one planted cause each, so this measures clear-cut cases, not messy real ones. For duplicates and wrong dates the app itself proves the fix and hands it to the AI (`checkedFixes`), so those rows test whether the AI uses it.

| Cause | Right |
|---|---|
| SETTLEMENT_ROUNDING | 5 of 5 |
| DUPLICATE_FILL | 5 of 5 |
| WRONG_TRADE_DATE | 5 of 5 |
| MISSING_FILL | 4 of 5 |
| NOT_SETTLED | 5 of 5 |
| UNKNOWN | 5 of 5 |

| Case | Planted cause | AI said | Cause | Escalation |
|---|---|---|:-:|:-:|
| Three fills rounded one by one | SETTLEMENT_ROUNDING | SETTLEMENT_ROUNDING | ✓ | ✓ |
| Twelve fills rounded one by one | SETTLEMENT_ROUNDING | SETTLEMENT_ROUNDING | ✓ | ✓ |
| Thirty fills, the rounding adds up to a critical break | SETTLEMENT_ROUNDING | SETTLEMENT_ROUNDING | ✓ | ✓ |
| Buys and sells rounded one by one | SETTLEMENT_ROUNDING | SETTLEMENT_ROUNDING | ✓ | ✓ |
| Rounding, with look-alike fills of two clients | SETTLEMENT_ROUNDING | SETTLEMENT_ROUNDING | ✓ | ✓ |
| One fill recorded twice | DUPLICATE_FILL | DUPLICATE_FILL | ✓ | – |
| A small duplicate among six fills | DUPLICATE_FILL | DUPLICATE_FILL | ✓ | – |
| A sell recorded twice | DUPLICATE_FILL | DUPLICATE_FILL | ✓ | – |
| A duplicate next to a cancelled fill | DUPLICATE_FILL | DUPLICATE_FILL | ✓ | – |
| A duplicate too small to be critical | DUPLICATE_FILL | DUPLICATE_FILL | ✓ | – |
| Booked a day early, seen from the wrong date | WRONG_TRADE_DATE | WRONG_TRADE_DATE | ✓ | – |
| Booked a day late, seen from the right date | WRONG_TRADE_DATE | WRONG_TRADE_DATE | ✓ | – |
| Two days early, among other fills | WRONG_TRADE_DATE | WRONG_TRADE_DATE | ✓ | – |
| A sell on the wrong date | WRONG_TRADE_DATE | WRONG_TRADE_DATE | ✓ | – |
| A wrong date, with look-alike fills | WRONG_TRADE_DATE | WRONG_TRADE_DATE | ✓ | – |
| Settled, but no fills at all | MISSING_FILL | MISSING_FILL | ✓ | ✓ |
| One of three fills never arrived | MISSING_FILL | MISSING_FILL | ✓ | ✓ |
| A lost fill, with look-alike fills | MISSING_FILL | MISSING_FILL | ✓ | ✓ |
| A tiny settled position without fills | MISSING_FILL | UNKNOWN | ✗ | ✓ |
| A large lost fill | MISSING_FILL | MISSING_FILL | ✓ | ✓ |
| One fill, nothing settled | NOT_SETTLED | NOT_SETTLED | ✓ | ✓ |
| Four fills, nothing settled | NOT_SETTLED | NOT_SETTLED | ✓ | ✓ |
| A sell, nothing settled | NOT_SETTLED | NOT_SETTLED | ✓ | ✓ |
| Look-alike fills, nothing settled | NOT_SETTLED | NOT_SETTLED | ✓ | ✓ |
| A tiny position, nothing settled | NOT_SETTLED | NOT_SETTLED | ✓ | ✓ |
| Settled less than recorded, no fill matches | UNKNOWN | UNKNOWN | ✓ | ✓ |
| Look-alike fills that don't close the gap | UNKNOWN | UNKNOWN | ✓ | ✓ |
| Exactly half settled | UNKNOWN | UNKNOWN | ✓ | ✓ |
| A large shortfall with buys and sells | UNKNOWN | UNKNOWN | ✓ | ✓ |
| Half a share short on a large position | UNKNOWN | UNKNOWN | ✓ | ✓ |
