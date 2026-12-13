# Agentic Recon

Core reconciliation logic that runs fully locally on an embedded H2 database, ported from [Reconciliation-Engine](https://github.com/KVamshiReddy/Reconciliation-Engine) as the base layer for an agentic resolution stack.

**Stack:** Java 21 · Spring Boot 3.5 · H2 (embedded) · Flyway · Spring Data JPA · springdoc-openapi

---

## The problem being modelled

The internal ledger records fractional positions at **8 decimal places** — a `$50` buy of AAPL at `189.45` is `0.26391660` shares. The clearing house settles that position at **2 decimal places**: `0.26`. The `0.00391660` delta is a reconciliation break.

At scale those deltas have to be detected, categorized by severity, auto-resolved where they are provably rounding artifacts, escalated where they are not, and audited either way. That is what this service does.

Every quantity is `BigDecimal`. `double` cannot represent `0.1` exactly and is never used for shares, prices, or notionals.

---

## Flow

```
POST /api/trades/simulate/batch?count=N
        │
        ▼
TradeSimulator ──► derives shares = notional / price at 8dp
        │
        ▼
LedgerService ──► idempotency check on (fillId, tradeDate)
        │
        ▼
trade_records          NUMERIC(18,8), indexed on (symbol, trade_date)
        │
        ▼
POST /api/settlement/generate
SettlementSimulator ──► sum per symbol, round 2dp HALF_UP
        │
        ▼
settlement_records     NUMERIC(18,2)
        │
        ▼
POST /api/reconciliation/run
BreakDetectionService ──► one task per symbol, parallel
        │
        ├── |diff| == 0                      → no break
        ├── |diff| ≤ 0.005                   → ROUNDING            → DETECTED
        ├── 0.005 < |diff| ≤ 0.10            → TOLERANCE_EXCEEDED  → UNDER_REVIEW
        ├── |diff| > 0.10                    → CRITICAL            → ESCALATED
        ├── ledger only                      → MISSING_SETTLEMENT  → ESCALATED
        └── settlement only                  → MISSING_INTERNAL    → ESCALATED
        │
        ▼
BreakService ──► auto-resolves ROUNDING only, writes audit_log
        │
        ▼
reconciliation_runs    RUNNING → COMPLETED | FAILED
```

---

## Key design decisions

| Decision | Why |
|---|---|
| `BigDecimal` everywhere | Exact decimal arithmetic. The entire problem is a precision difference; floating point would manufacture breaks of its own. |
| Embedded H2 in PostgreSQL mode | Runs with nothing but Java installed. The schema stays PostgreSQL-flavoured, so moving to a real Postgres later is a config change plus re-adding `trade_date` partitioning. |
| `(symbol, trade_date)` index on `trade_records` | Reconciliation is always scoped to one day, so the per-symbol sum reads a narrow index range. |
| Parallel detection, one task per symbol | Comparisons are independent and I/O-bound. Each future has its own `exceptionally()` handler, so one bad symbol yields no break instead of failing the run. |
| Pool sized `cores × 10` | Threads are blocked on database round trips, not burning CPU. Override with `reconciliation.thread-pool-size`. |
| Threshold re-checked at resolution | Detection and resolution are separately invocable, so resolution does not trust that detection ran under the same config. |
| Separate `TradeEvent` and `TradeRecord` | The ingestion edge never hands the persistence layer a half-built entity. Matters more once a real feed replaces the simulator. |
| Run transitions each in their own transaction | A run that dies mid-flight is still recorded as `FAILED`. One transaction around the whole cycle would roll that record back too. |
| Flyway, `ddl-auto: validate` | Schema is versioned and the app refuses to start if the entities have drifted from it. |

---

## Running it

Needs only **Java 21**: no Docker and no database server. The database is an embedded H2 file under `./data/`, created on first start.

```bash
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Flyway applies `V1__create_schema.sql` on startup (tables and indexes). Delete `./data/` to start from an empty database.

- **Swagger UI:** http://localhost:8080/swagger-ui.html: browse and call every endpoint.
- **H2 console:** http://localhost:8080/h2-console: JDBC URL `jdbc:h2:file:./data/agentic_recon`, user `sa`, empty password.

Then walk the flow:

```bash
curl -X POST "http://localhost:8080/api/trades/simulate/batch?count=50"
curl -X POST "http://localhost:8080/api/settlement/generate"
curl -X POST "http://localhost:8080/api/reconciliation/run"
curl "http://localhost:8080/api/reconciliation/breaks/open"
```

---

## API

**Trades**
```
POST /api/trades/simulate?date=YYYY-MM-DD
POST /api/trades/simulate/batch?count=N&date=YYYY-MM-DD
```

**Settlement**
```
POST /api/settlement/generate?date=YYYY-MM-DD
GET  /api/settlement/{symbol}?date=YYYY-MM-DD
```

**Reconciliation**
```
POST  /api/reconciliation/run?date=YYYY-MM-DD
GET   /api/reconciliation/runs?date=YYYY-MM-DD
GET   /api/reconciliation/runs/{runId}
POST  /api/reconciliation/runs/{runId}/auto-resolve
```

**Breaks**
```
GET   /api/reconciliation/breaks
GET   /api/reconciliation/breaks/open
GET   /api/reconciliation/breaks/run/{runId}
GET   /api/reconciliation/breaks/status/{status}
GET   /api/reconciliation/breaks/category/{category}
GET   /api/reconciliation/breaks/symbol/{symbol}
GET   /api/reconciliation/breaks/{breakId}/audit
PATCH /api/reconciliation/breaks/{breakId}/review?note=...
PATCH /api/reconciliation/breaks/{breakId}/close?note=...
```

---

## Configuration

```yaml
reconciliation:
  rounding-threshold: 0.00500000       # |diff| ≤ this  → ROUNDING, auto-resolvable
  critical-break-threshold: 0.10000000 # |diff| > this  → CRITICAL, escalated
  auto-resolve-enabled: true           # off → rounding breaks stay DETECTED for review
  thread-pool-size: 0                  # 0 → availableProcessors() × 10
```

---

## Deliberately not here yet

Each of these is a planned addition, to be built deliberately rather than inherited:

- **Kafka** — ingestion currently calls `LedgerService` directly. The seam is already in place: `TradeEvent` is a standalone DTO and the idempotency guard assumes redelivery.
- **Agentic layer** — the point of this repo. Break triage, resolution proposals, and escalation decisions driven by an agent rather than a threshold ladder.
- **Resilience4j** — retry and circuit breaker around the ledger write.
- **Micrometer / Prometheus / Grafana** — run and break metrics.
- **Tests** — no test sources at all right now.
- **PostgreSQL** — production-grade database with `trade_date` partitioning, alongside H2 for local runs.
- **Broker integration** — real fills in place of the simulator.
- **Dashboard** — the operations view over open breaks.

---

## Layout

```
src/main/java/com/agenticrecon/
├── AgenticReconApplication.java
├── audit/           AuditLog, AuditLogRepository
├── breaks/          Break, BreakRepository, BreakDetectionService, BreakService,
│                    BreakDetectionResult, AutoResolutionResult
├── config/          ReconciliationProperties, ThreadPoolConfig
├── constants/       Constants (BreakCategory, BreakStatus)
├── ingest/          TradeSimulator, TradeController
├── ledger/          TradeEvent, TradeRecord, TradeRecordRepository, LedgerService
├── reconciliation/  ReconciliationRun, ReconciliationRunRepository,
│                    ReconciliationRunService, ReconciliationService,
│                    ReconciliationRunResult, api/ReconciliationController
└── settlement/      SettlementRecord, SettlementRecordRepository,
                     SettlementSimulator, SettlementResult, SettlementController

src/main/resources/
├── application.yml          H2 datasource, thresholds
└── db/migration/V1__create_schema.sql
```
