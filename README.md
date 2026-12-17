# Agentic Recon

A reconciliation engine for fractional-share trading. It compares an 8-decimal internal ledger against a 2-decimal T+1 settlement file, sorts every discrepancy by severity, resolves the provably harmless ones, and leaves an audit trail for the rest. It is the base layer for an agentic resolution stack.

**Stack:** Java 21 · Spring Boot 3.5 · Spring Security · Spring Data JPA · Spring for Apache Kafka · Flyway · PostgreSQL (H2 as an optional fallback) · Bean Validation · springdoc-openapi · JUnit 5 · Testcontainers
**Frontend:** React 19 · TypeScript · Vite · TanStack Query · Tailwind CSS · types generated from the OpenAPI spec

Needs **Java 21** and **PostgreSQL** to run, and **Docker** to run the tests. No Node install is needed: the build fetches its own. With the `h2` profile it runs on Java alone, with an embedded database.

---

## The problem

The ledger records fractional positions at **8 decimal places**. A `$50` buy of AAPL at `189.45` is `0.26392188` shares. The clearing house settles at **2 decimal places**: `0.26`. The `0.00392188` delta is a reconciliation break.

Across many fills those deltas have to be detected, classified, auto-resolved when they are provably rounding artifacts, escalated when they are not, and audited either way. Every quantity is `BigDecimal`; `double` is never used for shares, prices or notionals.

---

## Running it

The app uses **PostgreSQL**. Once, create its database and user (pgAdmin, or `psql -U postgres`):

```sql
CREATE USER agentic_recon WITH PASSWORD 'choose-a-password';
CREATE DATABASE agentic_recon OWNER agentic_recon;
```

and give the app the password through an environment variable (PowerShell; reopen the terminal afterwards):

```powershell
[Environment]::SetEnvironmentVariable("DB_PASSWORD", "choose-a-password", "User")
```

`DB_URL` (default `jdbc:postgresql://localhost:5432/agentic_recon`) and `DB_USERNAME` (default `agentic_recon`) can be overridden the same way. Flyway creates the tables on first start.

```bash
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
./mvnw test                     # 100 backend + 37 frontend tests; needs Docker running
```

**Tests** start their own throwaway PostgreSQL in Docker (Testcontainers), so Docker Desktop must be running. They never touch your database.

**No PostgreSQL?** Run on embedded H2 instead, stored in `./data/`: `mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2"`. The H2 console is then at http://localhost:8080/h2-console (JDBC URL `jdbc:h2:file:./data/agentic_recon`, user `sa`, empty password).

**Signing in:** at the very first start the app creates the platform admin, `admin`. Set `ADMIN_PASSWORD` before that first start to choose the password; otherwise a random one is written to the log once. Sign in, change it under **Account & access**, then add people, API keys for agents, or more companies. Details: [`frontend/AUTH.md`](frontend/AUTH.md).

Then open **http://localhost:8080**. The first build downloads Node into `target/` (cached in `~/.m2` afterwards) to build the UI; you don't need Node installed. For a backend-only build, add `-Dskip.npm -Dskip.installnodenpm`.

| | |
|---|---|
| Dashboard | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Database | pgAdmin → database `agentic_recon` |

To start from empty, drop and recreate the `agentic_recon` database (or, on H2, delete `./data/`). The server listens on `127.0.0.1` only: passwords and API keys must only travel over HTTPS, so put an HTTPS proxy in front before opening it to a network.

### Walk the flow

Every call needs a sign-in. For `curl`, create an API key with the **Operator** role under **Account & access** and use it:

```bash
KEY=ark_...    # the key, shown once when you create it
D=2026-12-10   # any business day
AUTH="Authorization: Bearer $KEY"
# 1. Trades: 200 random fills, recorded at the ledger precision (8dp by default)
curl -H "$AUTH" -X POST "localhost:8080/api/trades/simulate?count=200&tradeDate=$D"

# 2. Settlement: the clearing house view (2dp by default), settling T+1.
#    The fault parameters inject discrepancies so every break category appears.
curl -H "$AUTH" -X POST "localhost:8080/api/settlements/generate?tradeDate=$D&missing=1&phantom=1&tolerance=1&critical=1"

# 3. Reconcile
curl -H "$AUTH" -X POST "localhost:8080/api/runs?tradeDate=$D"

# 4. Work the open breaks
curl -H "$AUTH" "localhost:8080/api/breaks?open=true&tradeDate=$D"
curl -H "$AUTH" -X POST "localhost:8080/api/breaks/{breakId}/close" \
     -H "Content-Type: application/json" -d '{"note":"Late fill, booked next day"}'
curl -H "$AUTH" "localhost:8080/api/breaks/{breakId}/audit"
```

`tradeDate` is optional everywhere. It defaults to today in the market time zone, or the last business day on weekends and holidays. An explicit date must be a business day.

---

## How it works

```
POST /api/trades  ·  POST /api/trades/simulate
        │
        ▼
LedgerService ──► skips duplicates on (fillId, tradeDate), backed by a unique constraint
        │
        ▼
trade_records                NUMERIC(18,8)
        │
POST /api/settlements/generate  ·  POST /api/settlements/upload (CSV)
        │
        ▼
settlement_records           NUMERIC(18,2), keyed by trade date, settlement date = T+1
        │
POST /api/runs
        │
        ▼
ReconciliationService ──► one run per trade date at a time
        │   run row: RUNNING ──► COMPLETED | FAILED      (its own transactions)
        ▼
ReconciliationWorker  ──► ONE transaction: all or nothing
        │   1. read every ledger and settlement position for the date (2 queries)
        │   2. BreakClassifier, per symbol:
        │        |diff| == 0                 → no break
        │        |diff| ≤ 0.005              → ROUNDING            DETECTED
        │        0.005 < |diff| ≤ 0.10       → TOLERANCE_EXCEEDED  UNDER_REVIEW
        │        |diff| > 0.10               → CRITICAL            ESCALATED
        │        ledger only                 → MISSING_SETTLEMENT  ESCALATED
        │        settlement only             → MISSING_INTERNAL    ESCALATED
        │   3. supersede breaks an earlier run left open for this date
        │   4. save the new breaks
        │   5. auto-resolve ROUNDING breaks
        ▼
audit_log ──► one row per state change: what, who, why
```

### Break lifecycle

```
DETECTED ──► AUTO_RESOLVED                         (engine, ROUNDING only)
   │
   ├──► UNDER_REVIEW ◄──► ESCALATED
   │          │               │
   └──────────┴───────────────┴──► CLOSED          (operator: actor + note required)

any open status ──► SUPERSEDED                     (a newer run for the same date)
```

`AUTO_RESOLVED`, `CLOSED` and `SUPERSEDED` are terminal. An illegal move returns `409 Conflict`.

---

## Frontend

The UI in `frontend/` is bundled into the jar, so the app serves it at `/`. It's written for someone who has never seen a reconciliation before:

| Screen | What it does |
|---|---|
| **Home** (`/`) | Explains the problem with one worked trade ($50 → 0.26392188 shares → 0.26 settled, recalculated at the profile's precision), the five kinds of break and what happens to each, the daily flow, and a glossary. Shows where today stands |
| **Guided tour** | The demo, one step at a time: record trades, load a settlement file with chosen problems, reconcile, then open a break. Each step explains its result with the real numbers |
| **Dashboard** | One sentence saying where the selected date stands and what to do next, the three daily steps, and the latest run's results |
| **Positions** | Every symbol's ledger position next to its settled position, each at the profile's precision, with the digits settlement drops highlighted and each difference classified |
| **Breaks** | Filterable, paged workspace. Opening a break shows its figures, the review / escalate / close actions (a note is required) and its audit trail. Filters live in the URL, so any view can be bookmarked |
| **Runs** | Run history with a breaks-per-run chart; each run has a detail page with its breaks and the settings it used |
| **Settlement** | Generate settlement with fault injection, or drag and drop a CSV. The file is previewed first: which column is which (recognised, saved, or suggested by AI), the first rows and every invalid line, by line number. Change any column, then load |
| **Trades** | Simulate fills and browse the ledger |
| **Sign in** (`/login`) | Username and password. Every page needs a sign-in, and shows only your company's data |
| **Profile** | Edit the reconciliation profile (decimal places, rounding rule, thresholds, auto-resolve), with presets for common setups, a live preview of one order, and the change history. Admins save; everyone can preview |
| **Account & access** | Change your password. Admins also manage the company's people (role, disable, reset password) and API keys for agents |
| **Companies** | Platform admin only: add a company with its first admin, rename companies |

Every working page has a collapsible "How to read this page" box, and terms like *break*, *T+1* or *settlement* explain themselves on hover. The trade date in the top bar applies to every screen. The top bar also shows who is signed in; that username is what the audit trail records. There are light and dark themes.

**Developing the UI:** run the backend (`./mvnw spring-boot:run`), then in `frontend/` run `npm install` and `npm run dev` and open http://localhost:5173. Vite forwards `/api` to port 8080.

**API contract:** `frontend/openapi.json` is a snapshot of the backend's OpenAPI spec, and the TypeScript types are generated from it on every build. `OpenApiSnapshotTest` checks the snapshot against the live API. If you change an endpoint or a response, that test rewrites the file and fails once; build again and the TypeScript compiler points at every screen the change affects.

---

## Design decisions

| Decision | Why |
|---|---|
| `BigDecimal` everywhere; API decimals are **strings** | The whole problem is a precision difference. JSON numbers are parsed as binary floats by most clients and would invent breaks of their own. |
| One transaction for the reconciliation pass | A run saves all its breaks or none. A symbol that cannot be checked must never look like one that matched, so any error fails the run. |
| Run state changes in separate transactions | A run that dies part-way is still recorded as `FAILED`, with the reason. Runs found `RUNNING` at startup were interrupted and are marked `FAILED`. |
| Re-runs supersede instead of duplicating | The open queue shows each discrepancy once. Closed and auto-resolved breaks are history and are never touched. |
| A state machine for break status, with actor and note on every change | The audit trail stays meaningful: no reopening finished breaks, no anonymous or unexplained closes. |
| Optimistic locking on breaks | Two operators acting on the same break cannot overwrite each other silently; the second gets `409`. |
| Duplicate-fill check plus unique constraint | The check is cheap; the constraint is the real guarantee and also catches two deliveries of the same fill arriving at once. |
| Two aggregate queries instead of one query per symbol | One consistent snapshot of both sides, and no thread pool fighting over database connections. |
| T+1 from a business-day calendar | Fridays settle Monday; configured holidays are skipped. Settlement is keyed by trade date, so a weekend never collides. |
| Settlement loaded once per date unless `replace=true` | A settlement file is the complete picture for its date. Replacing swaps the whole set in one transaction. |
| Fault injection in the settlement simulator | Every break category can be demonstrated and tested on demand, deterministically. |
| Response objects, not database entities | The API shape can't change by accident when the schema does. |
| One `Clock`, in the market time zone | "Today" never depends on the server's time zone, and tests can pin time. |
| RFC 7807 problem responses | Every error has the same shape, with field-level `errors` where relevant. Unexpected errors never leak internals. |
| Flyway, `ddl-auto: validate` | The schema is versioned, and the app refuses to start if the entities drift from it. |

---

## API

Every endpoint needs a signed-in person (session cookie and CSRF token, as the web app does) or an API key (`Authorization: Bearer ark_...`), and sees only the caller's company. A call the caller's role does not allow answers `403`. The roles per endpoint are in [`docs/AGENTS.md`](docs/AGENTS.md#3-what-each-role-may-do).

All list endpoints are paged: `?page=0&size=50&sort=field,desc` (max size 200). Responses look like `{"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}`.

**Trades**
```
POST /api/trades                                  body: fillId, userId, symbol, shares, price, notional, tradeDate
                                                  201 RECORDED · 200 DUPLICATE
POST /api/trades/simulate?count=1..10000&tradeDate=
GET  /api/trades?tradeDate=&symbol=
```

**Settlement**
```
POST /api/settlements/generate?tradeDate=&replace=&missing=&phantom=&tolerance=&critical=
POST /api/settlements/upload/preview?tradeDate=&symbolColumn=&quantityColumn=&tradeDateColumn=
                                                  multipart "file"; saves nothing, shows columns, sample, problems
POST /api/settlements/upload?tradeDate=&replace=&symbolColumn=&quantityColumn=&tradeDateColumn=&mappingSource=&fileHash=
                                                  multipart "file": CSV with a symbol and a settled shares column
GET  /api/settlements?tradeDate=
```

**Positions** (ledger vs settlement side by side, no run created)
```
GET  /api/positions?tradeDate=
GET  /api/overview?tradeDate=                        dashboard summary for one trade date
GET  /api/settings                                    current trade date, holidays, thresholds, scales
GET  /api/profile                                     the reconciliation profile (precision, rounding, thresholds)
PUT  /api/profile                                     change it (audited; ADMIN)
GET  /api/profile/history                             every change made to the profile
```

**Runs**
```
POST /api/runs?tradeDate=                         201, the completed run's summary
GET  /api/runs?tradeDate=
GET  /api/runs/{runId}
POST /api/runs/{runId}/auto-resolve
```

**Breaks**
```
GET  /api/breaks?status=&open=&category=&symbol=&runId=&tradeDate=
GET  /api/breaks/{breakId}
GET  /api/breaks/{breakId}/audit
POST /api/breaks/{breakId}/notes                  body: {"note": "..."}   adds to the audit trail, status unchanged
POST /api/breaks/{breakId}/review                 body: {"note": "..."}
POST /api/breaks/{breakId}/escalate
POST /api/breaks/{breakId}/close                  people and OPERATOR keys only, never AGENT keys
```

**Sign-in and administration** (see [`frontend/AUTH.md`](frontend/AUTH.md))
```
GET  /api/auth/me  ·  POST /api/auth/login  ·  POST /api/auth/logout  ·  POST /api/auth/password
GET  /api/admin/users  ·  POST /api/admin/users  ·  PUT /api/admin/users/{username}
POST /api/admin/users/{username}/password                                      ADMIN
GET  /api/admin/api-keys  ·  POST /api/admin/api-keys  ·  POST /api/admin/api-keys/{id}/revoke   ADMIN
GET  /api/admin/companies  ·  POST /api/admin/companies  ·  PUT /api/admin/companies/{code}  platform admin
```

### Settlement file format

```csv
symbol,settled_shares
AAPL,12.34
MSFT,0.50
```

The header is required. Columns may be in any order, other columns are ignored, and quoted fields (`"Apple, Inc."`) are fine. Quantities must be non-negative with no more decimal places than the profile's `settlementScale` (2 by default), and each symbol may appear only once. Every bad line is reported at once, with its line number.

**Which column is which** is decided before anything is read, in this order:

1. **Saved:** someone confirmed the columns for a file with the same header before (table `settlement_column_mappings`, per company).
2. **Recognised names:** `symbol` / `Ticker` / `Sym`, `settled_shares` / `Qty Settled` / `Settled Qty` …, and optionally `Trade Date` / `Trade Dt`. A plain `Quantity` or `Shares` is *not* taken as the settled quantity: it could be the quantity traded, and the wrong column would turn every symbol into a break.
3. **AI suggestion** (only in the preview, only when switched on, see below): the model sees the header and the first 5 rows, never the whole file. Its answer is checked in Java (the columns exist, the values look like symbols and numbers) before it is offered.
4. **None:** a person chooses the columns.

On the **Settlement** page a file is always previewed first (`POST /api/settlements/upload/preview`): the columns, where they came from, the first rows as they would be stored, and every problem. Any column can be changed. An AI suggestion must be ticked as checked. Loading sends the confirmed columns and the preview's `fileHash` with the file; a different file is refused (`409`), and the columns are remembered for the next file with this header. If the file has a trade date column, every row must be for the trade date being loaded (`2026-12-10`, `20261210` or `12/10/2026`).

Without a preview (`curl`, scripts), `POST /api/settlements/upload` reads saved or recognised columns only, never asks the AI, and takes the columns as `symbolColumn=&quantityColumn=&tradeDateColumn=` if given.

---

## Configuration

The calendar is set in `application.yml`:

```yaml
reconciliation:
  zone: America/New_York                # decides "today"
  holidays: [2026-12-25, 2027-01-01]    # skipped by T+1, rejected as trade dates
```

Precision, rounding and thresholds live in each company's **reconciliation profile**, stored in the database (table `reconciliation_profiles`). A new company starts with the defaults below. Read it with `GET /api/profile`; an admin changes it on the Profile page or with `PUT /api/profile`:

| Setting | Default | Meaning |
|---|---|---|
| `ledgerScale` | 8 | decimal places our ledger keeps (0–18); a fill with more is rejected |
| `settlementScale` | 2 | decimal places the counterparty settles at (0–18) |
| `settlementRounding` | HALF_UP | how the counterparty rounds to `settlementScale` (any `RoundingMode` except UNNECESSARY) |
| `roundingThreshold` | 0.005 | \|diff\| ≤ this → ROUNDING, auto-resolvable |
| `criticalThreshold` | 0.1 | \|diff\| > this → CRITICAL (must be above `roundingThreshold`) |
| `autoResolveEnabled` | true | false → ROUNDING breaks stay DETECTED until resolved by hand |

```json
PUT /api/profile
{"name":"6dp broker","ledgerScale":6,"settlementScale":2,"settlementRounding":"DOWN",
 "roundingThreshold":0.01,"criticalThreshold":0.5,"autoResolveEnabled":true}
```

A change applies from then on. Data already recorded is never rounded, every change is audited (`GET /api/profile/history`), and each run stores a copy of the settings it used.

### AI (Spring AI + Amazon Bedrock)

Off by default: the app and the tests need no AWS account. When it is off, everything works except the AI suggestion in the settlement preview, where people choose unfamiliar columns by hand.

To turn it on:

1. Check that your AWS account can use the model in its region (AWS turns models on at their first call; some need their terms accepted once, by an admin, in the Bedrock playground):
   `aws bedrock get-foundation-model-availability --region us-east-1 --model-id qwen.qwen3-coder-next` should show every status as `AVAILABLE` or `AUTHORIZED`.
2. Create an IAM user or role allowed only `bedrock:InvokeModel` (the Converse API uses it) on that model and its inference profile. Give the app its credentials the usual AWS way: `aws configure --profile ...` plus `AWS_PROFILE`, or `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY`. Never put them in `application.yml`.
3. Set the environment variables and start the app:

| Variable | Default | Meaning |
|---|---|---|
| `AI_CHAT_MODEL` | `none` | `bedrock-converse` turns the AI on |
| `BEDROCK_REGION` | `us-east-1` | region the calls go to. Not every region offers every model |
| `BEDROCK_MODEL` | `qwen.qwen3-coder-next` | Bedrock model or inference profile id. Any model with the Converse API works |

The log says `AI column suggestions are on` at startup. Each suggestion is one call of at most 2,000 output tokens, with a 30-second timeout. A failed or unusable answer never blocks an upload: the person picks the columns instead. Setting a monthly budget alarm in AWS Billing is worth it.

### Kafka ingestion

Trade fills can also arrive on a Kafka topic, a third way into the ledger next to `POST /api/trades` and the simulator. The consumer calls the same `LedgerService.record`, with the same validation, so a fill is treated the same whichever way it comes in. Off by default: without it the app never connects to a broker.

To try it locally (needs Docker):

```powershell
docker compose up -d                       # one Kafka broker on localhost:9092 (compose.yaml)
$env:KAFKA_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

The app creates both topics at startup if they are missing. Send a fill (the company code is the one in the admin screens):

```powershell
docker exec -it agentic-recon-kafka /opt/kafka/bin/kafka-console-producer.sh `
  --bootstrap-server localhost:9092 --topic trades.fills `
  --property parse.key=true --property key.separator="|"
```
```text
ACME:fill_1|{"companyCode":"ACME","fillId":"fill_1","userId":"user_1","symbol":"AAPL","shares":"0.26392188","price":"189.45","notional":"50.00","tradeDate":"2026-12-17"}
```

**Message format:** JSON with `companyCode, fillId, userId, symbol, shares, price, notional, tradeDate`. A message has no sign-in, so it names its company by code. Send the numbers as **strings**, because some producers turn JSON numbers into doubles and lose decimal places. Plain numbers are accepted too. Use `companyCode:fillId` as the key.

**When a fill can't be recorded:**

| Outcome | What happens |
|---|---|
| Recorded, or already in the ledger | Done. A redelivered fill is skipped as a duplicate, never counted twice. |
| Can never be recorded: bad JSON, a failed check, an unknown company, not a business day, too many decimal places | Sent straight to the dead-letter topic |
| Might pass later: the database briefly down, a timeout | Retried 3 times, 1 second apart, then sent to the dead-letter topic |

A message is never dropped silently. The dead-letter copy keeps the original text, and its headers carry the error (`kafka_dlt-exception-message`) and the original topic, partition and offset. Read the dead-letter topic with `kafka-console-consumer.sh --topic trades.fills.DLT --from-beginning --property print.headers=true`.

| Variable | Default | Meaning |
|---|---|---|
| `KAFKA_ENABLED` | `false` | `true` starts the consumer |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | the broker |
| `KAFKA_GROUP_ID` | `agentic-recon-ledger` | consumer group; every app instance uses the same one |
| `KAFKA_FILLS_TOPIC` | `trades.fills` | topic read |
| `KAFKA_DEAD_LETTER_TOPIC` | `trades.fills.DLT` | where failed messages go |

The partition count, replicas and retry timing are under `app.kafka` in `application.yml`. A new consumer group starts from the oldest message (`auto-offset-reset: earliest`), so fills sent before the app first connected are not missed.

---

## Roadmap

These are deliberately left to build by hand, as learning projects. The code has seams ready for each.

- **Resilience:** retry and circuit breaking around ledger writes and runs. A failed write should go to a dead-letter queue, never be silently dropped.
- **Monitoring:** run and break metrics (Micrometer/Actuator), dashboards, alerting on `FAILED` runs and ageing breaks.
- **Agentic tool calling:** the Spring AI and Bedrock setup is in place (see [AI](#ai-spring-ai--amazon-bedrock)); next is an agent that triages `TOLERANCE_EXCEEDED`, `CRITICAL` and missing breaks using tools over this API, proposes a resolution with its reasoning, and acts through the same state machine. Ready for it: API keys with an `AGENT` role (read, note, review, escalate, never close), notes on breaks, and the audit trail recording `apikey:<name>`. See [`docs/AGENTS.md`](docs/AGENTS.md).
- **Frontend:** an operations view over open breaks.
- **PostgreSQL partitioning:** range-partition `trade_records` by `trade_date` once volumes grow.
- **Sign-in hardening:** lock out or slow down repeated wrong passwords, sign-in through an external provider (OIDC), and shared sessions for more than one app instance. See [`frontend/AUTH.md`](frontend/AUTH.md).

---

## Layout

```
src/main/java/com/agenticrecon/
├── AgenticReconApplication.java
├── audit/           AuditLog, AuditService, AuditEntryResponse
├── auth/            SecurityConfig (who may call what), Role, ApiKeyAuthenticationFilter,
│                    AuthController (/api/auth), AdminController (people, API keys),
│                    CompanyController, AppUser, ApiKey, Company, BootstrapAdmin
├── breaks/          Break, BreakStatus (state machine), BreakCategory, BreakClassifier,
│                    BreakService, BreakController, BreakFilter, request/response types
├── common/          TradingCalendar (T+1), Decimals, error/ (exceptions, GlobalExceptionHandler)
├── config/          ReconciliationProperties (validated), TimeConfig (Clock),
│                    OpenApiConfig, SpaConfig (serves the UI, deep links), AiConfig (AI on/off)
├── ingest/          TradeController, TradeSimulator, request/response types
│   └── kafka/       TradeFillListener (fills from Kafka), TradeFillMessage, KafkaIngestConfig
│                    (topics, retries, dead-letter topic)
├── ledger/          TradeEvent, TradeRecord, LedgerService, TradeRecordRepository
├── overview/        OverviewController (/api/overview, /api/settings)
├── profile/         ReconciliationProfile (precision, rounding, thresholds), ProfileService,
│                    ProfileController (/api/profile), request/response types
├── reconciliation/  ReconciliationService, ReconciliationWorker, ReconciliationRunService,
│                    RunController, PositionController, run types
└── settlement/      SettlementService (generate + faults, preview, upload), SettlementController,
                     CsvReader, SettlementCsvParser, ColumnMapping, KnownColumns (names, no AI),
                     ColumnMappingService (saved → names → AI), ColumnSuggester, AiColumnSuggester,
                     SavedColumnMapping, SettlementRecord

src/main/resources/
├── application.yml   PostgreSQL by default; the "h2" profile at the end of the file
└── db/migration/    V1__create_schema.sql, V2__precision_profile.sql,
                     V3__companies_users_tenancy.sql, V4__settlement_column_mappings.sql

src/test/java/com/agenticrecon/
├── breaks/          BreakClassifierTest, BreakStatusTest
├── common/          TradingCalendarTest
├── settlement/      SettlementCsvParserTest, AiColumnSuggesterTest (a fake model, never Bedrock)
├── ReconciliationApiTest        end to end through the HTTP API
├── SettlementImportApiTest      unfamiliar files: preview, AI suggestion (fake), confirm, remember
├── ProfileApiTest               precision profiles: validation, history, runs keep their settings
├── AuthApiTest                  sign-in, CSRF, roles, API keys, people, companies
├── TenantIsolationTest          one company never sees or changes another's data
├── RunFailureTest               failed runs are recorded and leave nothing behind
├── KafkaIngestTest              fills from Kafka: recorded once, bad ones on the dead-letter topic
├── OpenApiSnapshotTest          keeps frontend/openapi.json in step with the API
├── ApiTestSupport               shared helpers: sign-in, API keys, requests
├── TestcontainersConfiguration  the throwaway PostgreSQL the tests run against
└── KafkaTestcontainersConfiguration  the throwaway Kafka broker, for KafkaIngestTest only

frontend/
├── openapi.json     API contract snapshot (types are generated from it)
├── AUTH.md          how sign-in, roles and API keys work
├── src/api/         typed client, React Query hooks, sign-in calls
├── src/state/       who is signed in; selected trade date and theme
├── src/components/  layout, sign-in gate, tables, charts, break panel, badges, help boxes
├── src/pages/       Home, Tour, Dashboard, Positions, Breaks, Runs, RunDetail, Settlement,
│                    Trades, Profile, Login, Account, Companies, NotFound
└── src/lib/         decimal, precision, calendar and break-state helpers (with tests)

docs/
└── AGENTS.md        building an agent against the API: keys, roles, a triage loop
```
