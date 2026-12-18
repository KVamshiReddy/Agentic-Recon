# Plan: positions carried over from day to day

Status: proposal, not built. Written 2026-12-18.

## The problem

Today a run compares **one day's activity**: the ledger's buys minus sells for
trade date T against a settlement file for T. Many clearing houses send
**holdings** instead: what the customer holds in total after settlement on
T+1, including everything from every earlier day. Comparing one day's
activity with total holdings turns every symbol into a break.

## What changes

### 1. A setting per company: what the settlement file holds

Add `settlementBasis` to the reconciliation profile:

- `ACTIVITY` (today's behaviour, the default): the file holds one trade date's
  net quantity per symbol.
- `HOLDINGS`: the file holds the total position per symbol as of the
  settlement date.

Everything below only applies to `HOLDINGS`.

### 2. Opening balances

A customer that starts using the app already holds positions. Add a table
`opening_positions (company_id, as_of_trade_date, symbol, shares)` and a CSV
load for it, the same way settlement files are loaded (preview, columns,
every bad line reported). Without an opening balance, holdings start at zero.

### 3. Ledger holdings, worked out each time

Holdings for trade date T = opening balance + every fill (buys minus sells,
not cancelled) from the opening date up to and including T.

Start by **adding it up in one query each time**, with an index on
`(company_id, symbol, trade_date)`. It is always right, even after a late fill
or a cancel on an earlier date, because nothing is stored that could go stale.
Add stored daily snapshots only when that query gets slow. Partitioning
`trade_records` by trade date (already on the roadmap) helps both.

### 4. What the clearing house should hold is not the ledger total

This is the main design point. The clearing house rounds **each day** to its
precision (2 decimal places by default), and those rounded days add up. Our
ledger keeps 8 places, so the leftover fractions add up too:

```text
day 1: ledger 0.26392188   settled 0.26
day 2: ledger 0.26392188   settled 0.26
holdings: ledger 0.52784376 vs settled 0.52  ->  difference 0.00784376
```

Each day was a harmless rounding difference, but the total is now past the
0.005 rounding threshold and would show as a tolerance break.

So in `HOLDINGS` mode a run compares settlement with the **expected settled
holdings**: the opening balance plus each day's net, rounded the way the
clearing house rounds (the profile's `settlementScale` and `settlementRounding`).
The ledger total minus that figure is the **fractional remainder** the broker
itself holds for its customers. It is shown next to each position and tracked
as a figure of its own, not raised as a break.

### 5. Breaks that carry over

In `HOLDINGS` mode a difference that nobody fixed on Monday is still there on
Tuesday. Raising it again as a new break every day would flood the queue.
Instead:

- A run looks for an open break for the same symbol with the same difference
  from an earlier date, and **carries it forward**: the break stays the same
  one, with a new "last seen" trade date, and its age counts from when it was
  first seen (the ageing alerts use that).
- A different difference for the symbol supersedes the old break, as a
  re-run does today.
- A carried-forward break is closed only by a person, as today.

### 6. Late changes make later runs stale

A late fill or a cancel on trade date T changes the holdings of T and of
every later date. The cancel response already says `rerunNeeded` for T. In
`HOLDINGS` mode every completed run from T onwards is marked **stale**. The
Runs page shows it, and the operations check alerts on stale runs that are
older than a day.

### 7. The Positions page

For `HOLDINGS`, each symbol shows: opening balance, the day's buys and sells,
ledger holdings, expected settled holdings, settled holdings, and the
fractional remainder. That one row tells the whole story of a break.

## Order of work

1. `settlementBasis` on the profile, the `opening_positions` table and its
   CSV load.
2. The holdings query and the expected-settled-holdings calculation, with
   tests built from the two-day example above.
3. Runs in `HOLDINGS` mode, plus stale runs after late changes.
4. Carried-forward breaks.
5. The Positions page.

## Decide before building

- **Which file will real customers send:** activity, holdings, or both? If
  some send both, add a third basis that checks both.
- **The fractional remainder:** is it booked anywhere (a broker inventory
  account)? If so, the app should reconcile it against that account too.
- **Accounts come next** (see the roadmap). Every new table here should have
  an `account` column from the start, so that change doesn't need a second
  migration of the same tables.
- **Corporate actions:** a stock split changes holdings overnight. That needs
  the holdings from this plan, so it comes after.
