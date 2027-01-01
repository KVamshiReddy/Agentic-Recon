# Agentic Recon

A broker's own records and the clearing house's rarely match exactly. This app finds every difference in a fractional-share ledger, and has an AI agent explain the serious ones. When the app can prove a fix, a person approves it and the break clears.

1. **Find:** the engine compares an 8-decimal ledger with a 2-decimal settlement file and sorts each difference by severity. Harmless rounding resolves itself.
2. **Explain:** for new serious breaks, the agent looks at the fills, the settlement and the history. A Slack message says what broke and what it thinks happened.
3. **Fix:** a duplicate fill, or one on the wrong date, comes with a proposed fix the app has checked against the figures. A person approves it.
4. **Prove:** the app reconciles again, and the break is gone. The audit trail shows who did what, and why.

**How often is the agent right?** It named the right cause for **29 of 30** breaks with planted causes: see the [scorecard](docs/SCORECARD.md) and [how it got there](#how-good-is-it).

**What the agent can't do:** change the ledger, close a break, or propose a fix of its own. It reads and advises; plain code does the arithmetic, and people decide.

**Stack:** Java 21 · Spring Boot 3.5 · Spring Security · Spring Data JPA · Spring AI (Amazon Bedrock) · Spring for Apache Kafka · Spring Boot Actuator + Micrometer (Prometheus) · Flyway · PostgreSQL (H2 as an optional fallback) · Bean Validation · springdoc-openapi · JUnit 5 · Testcontainers · Docker
**Frontend:** React 19 · TypeScript · Vite · TanStack Query · Tailwind CSS · types generated from the OpenAPI spec

Runs entirely in **Docker**, or with **Java 21** and **PostgreSQL** (then Docker is only for the tests and Kafka). No Node or Maven install is needed. Optional: AI through **Amazon Bedrock** (Qwen3 Coder Next by default) that suggests settlement file columns and triages breaks, and trade fills from **Kafka**, both off by default. Step-by-step start: [Getting started](#getting-started).

---

## The problem

The ledger records fractional positions at **8 decimal places**. A `$50` buy of AAPL at `189.45` is `0.26392188` shares. The clearing house settles at **2 decimal places**: `0.26`. The `0.00392188` delta is a reconciliation break.

Across many fills those deltas have to be detected, classified, auto-resolved when they are provably rounding artifacts, escalated when they are not, and audited either way. Every quantity is `BigDecimal`; `double` is never used for shares, prices or notionals.

---

## Getting started

The commands are for **Windows PowerShell**, run from the project folder. On macOS or Linux, use `./mvnw` instead of `.\mvnw.cmd` and `export NAME=value` instead of `$env:NAME = "value"`.

**Two ways to run it:** [everything in Docker](#everything-in-docker), the quickest, or steps 1 to 8 below, which run the app with Maven and suit working on the code.

### Everything in Docker

Needs only Git and Docker Desktop, running.

1. Get the code (step 2 below), then copy `.env.example` to `.env`.
2. In `.env`, remove the `#` in front of these two lines and fill them in:

   ```text
   DB_PASSWORD=choose-a-password
   ADMIN_PASSWORD=pick-a-long-admin-password
   ```

3. Start it. The first build takes a few minutes:

   ```powershell
   docker compose up -d --build
   ```

4. Open **http://localhost:3000** and sign in as `admin`.

| Container | What it is | Reachable from your machine |
|---|---|---|
| `frontend` | nginx: serves the UI and forwards API calls to the backend (`frontend/Dockerfile`, `frontend/nginx.conf`) | http://localhost:3000 |
| `backend` | the Spring Boot app, API only (`Dockerfile`) | through the frontend only; Swagger UI is at http://localhost:3000/swagger-ui/index.html |
| `db` | PostgreSQL 16, its data in the `db-data` volume | no |
| `kafka` | one Kafka broker, used only with `KAFKA_ENABLED=true` | `localhost:9092` |

- **Settings:** the backend reads `.env`, so AI and Kafka are turned on there; then run `docker compose up -d` again. Addresses and ports are fixed in `compose.yaml`. A `DB_PASSWORD` or `ADMIN_PASSWORD` set in Windows or the terminal wins over `.env`.
- **AI:** the container can't see your `aws configure` profile, so put the AWS keys in `.env`.
- **After changing the code:** `docker compose up -d --build`. The image build skips the tests, so [run them](#run-the-tests) first.
- **Status and logs:** `docker compose ps` and `docker compose logs -f backend`.
- **Stop:** `docker compose down` keeps the database. `docker compose down -v` **deletes it**.

This database is separate from the one in step 3.

**On a public server**, with HTTPS, backups and CI: see [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md).

### 1. Install the prerequisites

| Tool | Needed for | Check |
|---|---|---|
| **Java 21** (JDK) | building and running the app | `java -version` shows 21 |
| **Git** | getting the code | `git --version` |
| **Docker Desktop**, running | the tests, Kafka, and the easy PostgreSQL option in step 3 | `docker info` answers without an error |
| **PostgreSQL 16** | the database, unless you run it in Docker (step 3) | pgAdmin, or `psql --version` |
| AWS CLI, *optional* | only for the AI features | `aws --version` |

Node and Maven are **not** needed: the Maven wrapper (`mvnw`) downloads Maven, and the build downloads its own Node to build the UI.

### 2. Get the code

```powershell
git clone https://github.com/KVamshiReddy/Agentic-Recon.git
cd Agentic-Recon
```

### 3. Create the database (once)

Choose one.

**A. PostgreSQL in Docker (easiest).** Creates the database and user, and keeps the data in a Docker volume between restarts:

```powershell
docker run -d --name agentic-recon-db `
  -e POSTGRES_USER=agentic_recon -e POSTGRES_PASSWORD=choose-a-password -e POSTGRES_DB=agentic_recon `
  -p 127.0.0.1:5432:5432 -v agentic-recon-db:/var/lib/postgresql/data postgres:16-alpine
```

If a PostgreSQL of your own already uses port 5432, use `-p 127.0.0.1:5433:5432` instead and, in step 4, also set `$env:DB_URL = "jdbc:postgresql://localhost:5433/agentic_recon"`. After a reboot, start it again with `docker start agentic-recon-db`.

**B. A PostgreSQL you installed.** In pgAdmin's query tool, or `psql -U postgres`:

```sql
CREATE USER agentic_recon WITH PASSWORD 'choose-a-password';
CREATE DATABASE agentic_recon OWNER agentic_recon;
```

**C. No database server at all.** Skip this step and use embedded H2 (see [Running without PostgreSQL](#running-without-postgresql)).

Flyway creates the tables at the app's first start, whichever you choose.

### 4. Set the passwords

In the terminal you will start the app from:

```powershell
$env:DB_PASSWORD    = "choose-a-password"          # the database password from step 3
$env:ADMIN_PASSWORD = "pick-a-long-admin-password" # at least 12 characters; used only at the very first start
```

These last until the terminal is closed. To keep them, set them for your Windows user instead, then open a new terminal:

```powershell
[Environment]::SetEnvironmentVariable("DB_PASSWORD", "choose-a-password", "User")
```

Without `ADMIN_PASSWORD`, the first start generates a random admin password and prints it once in the log, in a box starting `No users existed, so a platform admin was created`.

**Or keep them in a `.env` file** (works from a terminal and from an IDE): copy `.env.example` to `.env` in the project folder and fill in the lines you need, such as `DB_PASSWORD=choose-a-password`. The file is git-ignored. Real environment variables win over it. See [Settings in a .env file](#settings-in-a-env-file).

**Running from an IDE** (IntelliJ, VS Code): the IDE doesn't see variables set in a terminal. Use the `.env` file, or put the same variables in the run configuration's *Environment variables*.

### 5. Start the app

```powershell
.\mvnw.cmd spring-boot:run
```

The first start takes a few minutes: it downloads Maven, the Java libraries and Node, and builds the UI. Later starts take about 20 seconds. It is ready when the log shows:

```text
Started AgenticReconApplication in ... seconds
```

### 6. Sign in

Open **http://localhost:8080** and sign in as `admin` with your `ADMIN_PASSWORD`. You are the platform admin of the `DEFAULT` company. Change the password under **Account & access**, then add people, API keys for agents, or more companies there. Details: [`frontend/AUTH.md`](frontend/AUTH.md).

To see it work, open the **Guided tour**: it records trades, loads a settlement file with problems in it, reconciles, and opens a break, one step at a time.

| | |
|---|---|
| App | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Health and metrics | http://localhost:8081/actuator/health · http://localhost:8081/actuator/prometheus (see [Monitoring](#monitoring)) |
| Database | pgAdmin → database `agentic_recon` |

### 7. Optional: AI and Kafka

Both are off by default, and everything else works without them.

- **AI** (needs an AWS account): `$env:AI_CHAT_MODEL = "bedrock-converse"` before starting. Turns on the settlement column suggestions and the break triage. See [AI](#ai-spring-ai--amazon-bedrock).
- **Kafka ingestion:** `docker compose up -d kafka`, then `$env:KAFKA_ENABLED = "true"` before starting. See [Kafka ingestion](#kafka-ingestion).

To use both, in one terminal:

```powershell
docker compose up -d kafka
$env:DB_PASSWORD    = "choose-a-password"
$env:AI_CHAT_MODEL  = "bedrock-converse"
$env:KAFKA_ENABLED  = "true"
.\mvnw.cmd spring-boot:run
```

The log then shows `AI column suggestions are on`, `AI break triage is on` and `partitions assigned: [trades.fills-0, ...]`.

### 8. Stop

`Ctrl+C` in the app's terminal. `docker compose rm -sf kafka` stops Kafka (and drops its messages). `docker stop agentic-recon-db` stops the Docker database; its data stays in the volume.

### Run the tests

Docker Desktop must be running. The tests start their own throwaway PostgreSQL and Kafka in Docker and never touch your database or broker.

```powershell
.\mvnw.cmd test                                      # 211 backend + 46 frontend tests
.\mvnw.cmd test "-Dskip.npm" "-Dskip.installnodenpm" # backend only, faster
```

Four more tests click through the app in a real browser (Chrome): adding a duplicate trade, loading a settlement file, reconciling and approving the fix; inviting a new company's admin, who chooses a password and signs in; connecting Slack (a stand-in); and asking for a forgotten password. They start the built app themselves, on an in-memory database and port 18090:

```powershell
.\mvnw.cmd package
cd frontend
npm run e2e
```

### Running without PostgreSQL

Embedded H2, stored in `./data/`, needs nothing but Java:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2"
```

The H2 console is at http://localhost:8080/h2-console (JDBC URL `jdbc:h2:file:./data/agentic_recon`, user `sa`, empty password).

### Starting from empty

Drop and recreate the `agentic_recon` database. For the Docker database: `docker rm -f agentic-recon-db`, `docker volume rm agentic-recon-db`, then step 3A again. On H2, delete `./data/`. The admin is created again at the next start, from `ADMIN_PASSWORD`.

### Troubleshooting

| What you see | Why, and what to do |
|---|---|
| `Port 8080 was already in use` | Another copy of the app is running, often one started from an IDE. Stop it first. |
| *Ask the AI* is greyed out, or the settlement preview says *AI suggestions are switched off* | The app says why next to the button. Either an admin switched AI off under **Connections**, or the running copy was started without `AI_CHAT_MODEL=bedrock-converse`. Check the startup log for `AI column suggestions are on`; in an IDE, set it in the run configuration. |
| *The AI could not be reached* | AWS credentials missing, or the model isn't available to your account in that region: run the `aws bedrock get-foundation-model-availability` check in [AI](#ai-spring-ai--amazon-bedrock). |
| `password authentication failed for user "agentic_recon"` | `DB_PASSWORD` doesn't match the password from step 3, or isn't set in this terminal. |
| In Docker: `dependency failed to start`, for `db` | Usually `DB_PASSWORD` isn't set: see `docker compose logs db`. |
| In Docker: the backend logs `password authentication failed` | `DB_PASSWORD` changed after the database was created. Use the first one, or delete the database with `docker compose down -v`. |
| `Connection to localhost:5432 refused` | PostgreSQL isn't running: `docker start agentic-recon-db`, or start your own server. |
| Tests fail with `Could not find a valid Docker environment` | Docker Desktop isn't running. |
| Sign-in fails for `admin` | The admin is created only at the very first start, from the `ADMIN_PASSWORD` set then. Later changes to `ADMIN_PASSWORD` do nothing. Use the password from that first start, or start from empty. |

The server listens on `127.0.0.1` only: passwords and API keys must only travel over HTTPS, so put an HTTPS proxy in front before opening it to a network. `compose.prod.yaml` does that: see [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md).

### Walk the flow

Every call needs a sign-in. For `curl`, create an API key with the **Operator** role under **Account & access** and use it:

```bash
KEY=ark_...    # the key, shown once when you create it
D=2026-12-10   # any trading day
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

`tradeDate` is optional everywhere. It defaults to today in the market time zone, or the last trading day on weekends and holidays. An explicit date must be a trading day.

---

## How it works

```
POST /api/trades  ·  POST /api/trades/simulate  ·  Kafka topic trades.fills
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

### Buys, sells and cancelled fills

A fill's `shares` is always a positive quantity; its `side` (`BUY` or `SELL`, default `BUY`) says which way it moved the position. A day's ledger position per symbol is **buys minus sells**, so it can be negative, and so can the settled quantity. Buys and sells that net to exactly zero, with nothing settled, are not a break.

A fill booked by mistake is **cancelled**, never deleted: `POST /api/trades/{fillId}/cancel?tradeDate=` with a `reason` (operators and admins; agents can't). It stays on the Trades page, struck through, with who cancelled it, when and why, and the audit trail records it. From then on it no longer counts. Cancelling twice changes nothing. To **correct** a fill, cancel it and record the right one under a new fill id. If the date was already reconciled, the answer says `rerunNeeded: true`: its breaks still reflect the old fills until the date is run again, and the Dashboard says so.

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

The UI in `frontend/` is bundled into the jar by the Maven build, so the app serves it at `/`. In Docker, nginx serves it from its own container instead. It's written for someone who has never seen a reconciliation before:

| Screen | What it does |
|---|---|
| **Home** (`/`) | The public page, no sign-in needed: the problem in one worked trade ($50 → 0.26392188 shares → 0.26 settled), the four steps (detect, explain, fix, prove), and a preview with example data |
| **Guided tour** | The demo, one step at a time: record trades, load a settlement file with chosen problems, reconcile, then open a break. Each step explains its result with the real numbers |
| **Dashboard** | One sentence saying where the selected date stands and what to do next, the three daily steps, the latest run's results, and the open breaks with their likely causes. If trades or settlement changed after the last run, it says so and offers to run again |
| **Positions** | Every symbol's ledger position next to its settled position, each at the profile's precision, with the digits settlement drops highlighted and each difference classified |
| **Breaks** | Filterable, paged workspace. Opening a break shows its figures side by side, the AI's likely cause, the review / escalate / close actions (a note is required), a note on its own, and its history. Filters live in the URL, so any view can be bookmarked. A break the app knows how to fix shows a **Proposed fix** to approve, then the figures before and after. With AI on: **Ask the AI** on a break, and **Triage this date with AI** for the whole date |
| **Runs** | Run history with a breaks-per-run chart; each run has a detail page with its breaks and the settings it used |
| **Settlement** | Generate settlement with fault injection, or drag and drop a CSV. The file is previewed first: which column is which (recognised, saved, or suggested by AI), the first rows and every invalid line, by line number. Change any column, then load |
| **Trades** | Simulate fills, browse the ledger with each fill's side, add a trade by hand (one that is missing, or the right version of a wrong one), and cancel a fill booked by mistake |
| **Sign in** (`/login`) | Username and password. Every page but Home needs a sign-in, and shows only your company's data |
| **Profile** | Edit the reconciliation profile (decimal places, rounding rule, thresholds, auto-resolve), with presets for common setups, a live preview of one order, and the change history. Admins save; everyone can preview |
| **Connections** | Admins only: connect the company's own Slack channel, send a test, and switch AI assistance on or off. The platform admin also sees which server settings are missing |
| **Account & access** | Change your password and email. Admins also manage the company's people (invite by email, role, disable, reset password) and API keys for agents |
| **Companies** | Platform admin only: add a company and invite its first admin by email, see whether its admins have joined, send them a new link, rename companies |

Every working page has a collapsible "How this page works" box, and terms like *break*, *T+1* or *settlement* explain themselves on hover. The trade date in the top bar applies to every screen. The top bar also shows who is signed in; that username is what the audit trail records.

**Developing the UI:** run the backend (`.\mvnw.cmd spring-boot:run`), then in `frontend/` run `npm install` and `npm run dev` and open http://localhost:5173. Vite forwards `/api` to port 8080.

**API contract:** `frontend/openapi.json` is a snapshot of the backend's OpenAPI spec, and the TypeScript types are generated from it on every build. `OpenApiSnapshotTest` checks the snapshot against the live API. If you change an endpoint or a response, that test rewrites the file and fails once; build again and the TypeScript compiler points at every screen the change affects.

---

## Design decisions

| Decision | Why |
|---|---|
| `BigDecimal` everywhere; API decimals are **strings** | The whole problem is a precision difference. JSON numbers are parsed as binary floats by most clients and would invent breaks of their own. |
| One transaction for the reconciliation pass | A run saves all its breaks or none. A symbol that cannot be checked must never look like one that matched, so any error fails the run. |
| Run state changes in separate transactions | A run that dies part-way is still recorded as `FAILED`, with the reason. Runs found `RUNNING` at startup were interrupted and are marked `FAILED`. |
| Re-runs supersede instead of duplicating | The open queue shows each discrepancy once. Closed and auto-resolved breaks are history and are never touched. A rerun that finds the same break again, unchanged, keeps what was decided (under review, escalated or closed) and people's notes. |
| A state machine for break status, with actor and note on every change | The audit trail stays meaningful: no reopening finished breaks, no anonymous or unexplained closes. |
| Optimistic locking on breaks | Two operators acting on the same break cannot overwrite each other silently; the second gets `409`. |
| Duplicate-fill check plus unique constraint | The check is cheap; the constraint is the real guarantee and also catches two deliveries of the same fill arriving at once. |
| Two aggregate queries instead of one query per symbol | One consistent snapshot of both sides, and no thread pool fighting over database connections. |
| Two calendars, worked out from their rules | Trade dates follow the exchange's holidays; T+1 follows the bank holidays, so Columbus Day trades but doesn't settle. Rules never run out, unlike a list. Settlement is keyed by trade date, so a weekend never collides. |
| Settlement loaded once per date unless `replace=true` | A settlement file is the complete picture for its date. Replacing swaps the whole set in one transaction. |
| Fault injection in the settlement simulator | Every break category can be demonstrated and tested on demand, deterministically. |
| Response objects, not database entities | The API shape can't change by accident when the schema does. |
| One `Clock`, in the market time zone | "Today" never depends on the server's time zone, and tests can pin time. |
| RFC 7807 problem responses | Every error has the same shape, with field-level `errors` where relevant. Unexpected errors never leak internals. |
| Flyway, `ddl-auto: validate` | The schema is versioned, and the app refuses to start if the entities drift from it. |

---

## API

Every endpoint needs a signed-in person (session cookie and CSRF token, as the web app does) or an API key (`Authorization: Bearer ark_...`), and sees only the caller's company. A changed role applies at the next call, and disabling a person or changing their password ends their open sessions (when they change it themselves, all but the one they are using). A call the caller's role does not allow answers `403`. The roles per endpoint are in [`docs/AGENTS.md`](docs/AGENTS.md#3-what-each-role-may-do).

All list endpoints are paged: `?page=0&size=50&sort=field,desc` (max size 200). Responses look like `{"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}`.

**Trades**
```
POST /api/trades                                  body: fillId, userId, symbol, side, shares, price, notional, tradeDate
                                                  201 RECORDED · 200 DUPLICATE
POST /api/trades/{fillId}/cancel?tradeDate=       body: reason. Cancel a fill (it stays listed, no longer counts)
POST /api/trades/simulate?count=1..10000&tradeDate=&sellPercent=0..100   (default 20)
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
GET  /api/settings                                    current trade date, market and settlement holidays, thresholds, scales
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
GET  /api/breaks/{breakId}/fixes                  ledger changes that would clear the break, often none
POST /api/breaks/{breakId}/fixes/approve          make one of them and reconcile again. People only
POST /api/breaks/{breakId}/triage                 AI triage of one open break: note, maybe escalate. People only
POST /api/breaks/triage?tradeDate=                AI triage of the date's open tolerance, critical and missing
                                                  breaks not triaged yet, up to 10 per call. People only
```

**Sign-in and administration** (see [`frontend/AUTH.md`](frontend/AUTH.md))
```
GET  /api/auth/me  ·  POST /api/auth/login  ·  POST /api/auth/logout  ·  POST /api/auth/password
GET  /api/admin/users  ·  POST /api/admin/users  ·  PUT /api/admin/users/{username}
POST /api/admin/users/{username}/password  ·  POST /api/admin/users/{username}/invite   ADMIN
GET  /api/admin/api-keys  ·  POST /api/admin/api-keys  ·  POST /api/admin/api-keys/{id}/revoke   ADMIN
GET  /api/admin/companies  ·  POST /api/admin/companies  ·  PUT /api/admin/companies/{code}  platform admin
POST /api/admin/companies/{code}/admins/{username}/invite                      platform admin
POST /api/auth/invite/check  ·  POST /api/auth/invite/accept  ·  POST /api/auth/forgot   no sign-in
PUT  /api/auth/email
GET  /api/admin/connections  ·  PUT /api/admin/connections/ai  ·  PUT, DELETE /api/admin/connections/slack
POST /api/admin/connections/slack/test                                         ADMIN
```

### Settlement file format

```csv
symbol,settled_shares
AAPL,12.34
MSFT,0.50
```

The header is required. Columns may be in any order, other columns are ignored, and quoted fields (`"Apple, Inc."`) are fine. Quantities are net: negative when more was sold than bought that day. They may have no more decimal places than the profile's `settlementScale` (2 by default), and each symbol may appear only once. Every bad line is reported at once, with its line number.

**Which column is which** is decided before anything is read, in this order:

1. **Saved:** someone confirmed the columns for a file with the same header before (table `settlement_column_mappings`, per company).
2. **Recognised names:** `symbol` / `Ticker` / `Sym`, `settled_shares` / `Qty Settled` / `Settled Qty` …, and optionally `Trade Date` / `Trade Dt`. A plain `Quantity` or `Shares` is *not* taken as the settled quantity: it could be the quantity traded, and the wrong column would turn every symbol into a break.
3. **AI suggestion** (only in the preview, only when switched on, see below): the model sees the header and the first 5 rows, never the whole file. Its answer is checked in Java (the columns exist, the values look like symbols and numbers) before it is offered.
4. **None:** a person chooses the columns.

On the **Settlement** page a file is always previewed first (`POST /api/settlements/upload/preview`): the columns, where they came from, the first rows as they would be stored, and every problem. Any column can be changed. An AI suggestion must be ticked as checked. Loading sends the confirmed columns and the preview's `fileHash` with the file; a different file is refused (`409`), and the columns are remembered for the next file with this header. If the file has a trade date column, every row must be for the trade date being loaded (`2026-12-10`, `20261210` or `12/10/2026`).

Without a preview (`curl`, scripts), `POST /api/settlements/upload` reads saved or recognised columns only, never asks the AI, and takes the columns as `symbolColumn=&quantityColumn=&tradeDateColumn=` if given.

---

## Configuration

**The calendar** follows the US rules for every year, worked out in `common/UsMarketHolidays.java`, so there is no list to keep up to date:

| | Closed | Effect |
|---|---|---|
| **Exchange holidays** (NYSE, Nasdaq) | New Year's Day, Martin Luther King Jr. Day, Washington's Birthday, Good Friday, Memorial Day, Juneteenth, Independence Day, Labor Day, Thanksgiving, Christmas. A Saturday holiday closes the Friday before (except New Year's Day), a Sunday one the Monday after. | Not a trade date: fills and runs for it are refused |
| **Settlement holidays** (nothing settles at NSCC) | The same, plus **Columbus Day** and **Veterans Day**. Of those two, one on a Sunday moves to Monday; one on a Saturday doesn't move. | Skipped by T+1, including the Friday before a Saturday holiday, when the banks are open but NSCC settles nothing (trades of Thu 2 Jul 2026 settled on Mon 6 Jul). On Columbus Day the market trades, but Friday's and Monday's trades both settle on Tuesday |

Only one-off closures, which no rule can predict, are set in `application.yml`:

```yaml
reconciliation:
  zone: America/New_York        # decides "today"
  extra-market-closures: []     # e.g. a national day of mourning: no trading
  extra-settlement-closures: [] # e.g. a DTC closure announced in an Important Notice
```

Check the exchange's and DTC's holiday notices once a year: the rules match the published calendar through 2028 (tested), but a one-off closure is only known when it is announced.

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

Off by default: the app and the tests need no AWS account. When it is on, the AI does two things:

- **Settlement column suggestions:** in the preview of an unfamiliar file (see [Settlement file format](#settlement-file-format)).
- **Break triage:** looks into an open break and writes a note with the likely cause, the figures behind it and a next step (see [Break triage](#break-triage) below).

When it is off, people choose unfamiliar columns by hand and look into breaks themselves; everything else works the same.

To turn it on:

1. Check that your AWS account can use the model in its region (AWS turns models on at their first call; some need their terms accepted once, by an admin, in the Bedrock playground):
   `aws bedrock get-foundation-model-availability --region us-east-1 --model-id qwen.qwen3-coder-next` should show every status as `AVAILABLE` or `AUTHORIZED`.
2. Create an IAM user or role allowed only `bedrock:InvokeModel` (the Converse API uses it) on that model and its inference profile. Give the app its credentials the usual AWS way: `aws configure --profile ...` plus `AWS_PROFILE`, or `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY`. Never put them in `application.yml`. On a server, see [AWS credentials when the app is deployed](#aws-credentials-when-the-app-is-deployed).
3. Set the environment variables and start the app:

| Variable | Default | Meaning |
|---|---|---|
| `AI_CHAT_MODEL` | `none` | `bedrock-converse` turns the AI on |
| `BEDROCK_REGION` | `us-east-1` | region the calls go to. Not every region offers every model |
| `BEDROCK_MODEL` | `qwen.qwen3-coder-next` | Bedrock model or inference profile id. Any model with the Converse API works |
| `TRIAGE_MAX_BREAKS` | `10` | breaks triaged by one *Triage this date* click |
| `AUTO_TRIAGE_BREAKS` | `3` | new serious breaks the AI looks into by itself after each run; `0` turns that off |

The log says `AI column suggestions are on` and `AI break triage is on` at startup. Each column suggestion is one call of at most 2,000 output tokens, with a 30-second timeout. A failed or unusable answer never blocks an upload: the person picks the columns instead. Setting a monthly budget alarm in AWS Billing is worth it.

### Break triage

A person opens a break and clicks **Ask the AI**, or clicks **Triage this date with AI** on the Breaks page. The AI (an agent with tools) checks the break and answers with a likely cause, the figures it used, a next step, a confidence (low, medium, high), and whether someone more senior should decide.

**What it may look at:** read-only tools, each fixed to the one break being triaged. It can't ask for another break, symbol or company.

| Tool | What it returns |
|---|---|
| `ledgerFills` | the symbol's fills that day, with totals worked out in Java: ledger total, that total rounded once, the total if each fill is rounded separately, and fills that look like duplicates |
| `settlement` | what was settled for the symbol, whether settlement was loaded for the date, how many symbols it covers, file or simulated |
| `earlierBreaksForSymbol` | up to 10 earlier breaks for the symbol, to tell a one-off from a pattern |
| `checkedFixes` | the [proposed fixes](#proposed-fixes) for the break, already checked by the app |
| `history` | the break's audit trail |

**What it may change:** it always adds a note, and it escalates the break when it recommends that. It never closes a break and never moves one out of *Escalated*: a person makes the final call. Its note and escalation carry the actor `agent:triage` in the audit trail, and the note says who asked for it.

**Sensitive data and cost:**

- Every triage sends data to Amazon Bedrock and costs money, so it is limited. A person (`OPERATOR` or `ADMIN`) starts it, never an API key. The app itself starts it only for a run's new serious breaks, at most 3 per run, largest first (`AUTO_TRIAGE_BREAKS`), in every company; the [alert](#monitoring) then says what it found. *Triage this date* handles at most 10 breaks per click, skips breaks it has already triaged (a rerun that finds the same break again keeps its note and escalation), and stops at the first AI failure.
- Only what the triage needs is sent: the symbol, quantities, prices, fill ids, dates and the break's history. **Not sent:** the client user ids on the fills, the company's name, or people's usernames (the history says "a person" instead).
- Amazon Bedrock doesn't use prompts to train models and doesn't share them with the model's provider. The calls stay in your AWS account's region (`BEDROCK_REGION`).
- Tool results are given to the model as data, and the model is told to ignore any instructions inside them.

**Limits:** at most 6 rounds of tool calls per break (`app.triage.max-tool-rounds`); then it stops and records nothing. A failed call or an unreadable answer records nothing either: the person sees why and can try again. The model does no arithmetic: the tools hand it the totals.

**Checked against the figures:** the agent also names one of six causes, and plain code checks that it is possible. *A fill is missing from our ledger* can't be true when our ledger has more than was settled. An impossible answer is sent back once with the reason; if the second is impossible too, nothing is recorded.

#### How good is it?

[`docs/SCORECARD.md`](docs/SCORECARD.md) scores the real model on 30 breaks with planted causes, five of each kind. They are made up and clear-cut, so expect less on messy real ones.

| Version | Right cause |
|---|---|
| First | 25 of 30 |
| The direction of the difference given in words | 26 of 30 |
| Impossible causes sent back | 29 and 28 of 30 (two runs) |
| Answers that overlook a proven fix sent back | 29 of 30 |

The changes were made after seeing the misses, on the same 30 breaks, so the later scores are a little flattering. In the first version all five misses were breaks it couldn't explain: it named a cause instead of saying *unknown*.

To score it again after changing the prompt, the tools or the model (needs Docker and AWS credentials, and makes 30 paid AI conversations):

```powershell
.\mvnw.cmd test "-Dtest=TriageScorecard"
```

### Proposed fixes

An open break shows a **proposed fix** when plain arithmetic, not the AI, proves one:

- **Cancel a duplicate:** two fills of the same client have the same side, shares and price, and cancelling the later one clears the break.
- **Move a trade date:** taking a fill off one date and adding it to another, up to 3 trading days away, clears an open break on both.

A person (`OPERATOR` or `ADMIN`, never an API key) approves it. The app works the fix out again, refuses it if anything changed meanwhile, makes the change in one transaction, and reconciles the dates again. The old fill stays listed as cancelled, and the break's audit trail records the approval. If the new run doesn't finish, the fix stands and the date has to be run again.

### Kafka ingestion

Trade fills can also arrive on a Kafka topic, a third way into the ledger next to `POST /api/trades` and the simulator. The consumer calls the same `LedgerService.record`, with the same validation, so a fill is treated the same whichever way it comes in. Off by default: without it the app never connects to a broker.

To try it locally (needs Docker):

```powershell
docker compose up -d kafka                 # one Kafka broker on localhost:9092 (compose.yaml)
$env:KAFKA_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

The app creates both topics at startup if they are missing. Send a fill, then press `Ctrl+C` to leave the producer. `DEFAULT` is the company the first admin belongs to; use the code of another company to record fills for it:

```powershell
docker exec -it agentic-recon-kafka /opt/kafka/bin/kafka-console-producer.sh `
  --bootstrap-server localhost:9092 --topic trades.fills `
  --property parse.key=true --property key.separator="|"
```
```text
DEFAULT:fill_1|{"companyCode":"DEFAULT","fillId":"fill_1","userId":"user_1","symbol":"AAPL","shares":"0.26392188","price":"189.45","notional":"50.00","tradeDate":"2026-12-17"}
```

The fill then shows on the **Trades** page for its trade date (change `2026-12-17` to a trading day you are looking at).

**Message format:** JSON with `companyCode, fillId, userId, symbol, side, shares, price, notional, tradeDate`. `side` is `BUY` or `SELL` (left out: `BUY`). A message has no sign-in, so it names its company by code. Send the numbers as **strings**, because some producers turn JSON numbers into doubles and lose decimal places. Plain numbers are accepted too. Use `companyCode:fillId` as the key.

**Cancelling a fill:** send `{"type":"CANCEL","companyCode":"DEFAULT","fillId":"fill_1","tradeDate":"2026-12-17","reason":"Busted by the venue"}` with the same key as the fill, so it arrives after it. The audit trail records the actor `kafka`. A repeated cancel changes nothing; a cancel for a fill that isn't there goes to the dead-letter topic.

**When a fill can't be recorded:**

| Outcome | What happens |
|---|---|
| Recorded, or already in the ledger | Done. A redelivered fill is skipped as a duplicate, never counted twice. |
| Can never be recorded: bad JSON, a failed check, an unknown company, not a trading day, too many decimal places | Sent straight to the dead-letter topic |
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

### Monitoring

Health checks and metrics come from Spring Boot Actuator on a **port of their own**, `8081` (`MANAGEMENT_PORT`), never on the app's port. They need no sign-in, so keep that port inside your network: a load balancer and a Prometheus scraper reach it, people and agents don't. The app refuses to start if both ports are the same, because the metrics name every company.

| URL (on port 8081) | What |
|---|---|
| `/actuator/health` | `UP` or `DOWN`, with the database and disk |
| `/actuator/health/liveness`, `/actuator/health/readiness` | for container platforms (restart / send traffic) |
| `/actuator/prometheus` | every metric, in Prometheus format: the app's own below, plus JVM, HTTP, database pool and Kafka |

**The app's own metrics** (Prometheus names; every one is tagged `company` with the company code):

| Metric | Kind | What |
|---|---|---|
| `recon_runs_seconds_count`, `_sum`, `_max` | timer, tag `outcome` = completed / failed | reconciliation runs and how long they took |
| `recon_breaks_detected_total` | counter, tag `kind` = rounding / tolerance / critical / missing | breaks found by completed runs |
| `recon_breaks_auto_resolved_total` | counter | ROUNDING breaks the engine resolved |
| `recon_triage_seconds_count`, ... | timer, tag `outcome` = noted / escalated / failed | AI triage of one break |
| `recon_breaks_open` | gauge, tag `category` | breaks open right now |
| `recon_breaks_ageing` | gauge | open breaks past the ageing limit |
| `recon_monitor_last_check` | gauge | when the operations check last ran (epoch seconds) |

**The operations check** runs every minute (`MONITORING_INTERVAL`) over every company. It refreshes the gauges and raises an alert for:

- each run that ended **FAILED**, including runs cut off by a restart;
- each run that found **serious breaks** (critical, or missing on one side): one alert with the ten largest, and the AI's suggestion for the largest three when AI is on. After a rerun, only new or changed breaks are reported;
- breaks still **open more than 2 trading days** (`BREAK_AGEING_DAYS`) after their trade date. Each break is reported once, when it starts ageing, not at every check. A rerun that finds the same break again doesn't report it again.

Alerts are written to the log as warnings, starting `ALERT RUN_FAILED [ACME]`, `ALERT SERIOUS_BREAKS [ACME]` or `ALERT BREAKS_AGEING [ACME]`. Each alert goes to every `AlertNotifier` bean (`monitoring/AlertNotifier.java`), so e-mail would be one more class. What was reported is kept in the database, so a restart repeats nothing, and an alert that couldn't be delivered is tried again at the next check. `MONITORING_CHECKS=false` stops the check; the counters still count.

**Slack:** each company's admin pastes the address of a Slack incoming webhook under **Connections**, and that company's alerts are also posted there. The app posts a hello first, so a wrong address isn't saved. Only `https://hooks.slack.com/services/` addresses are accepted. The address is stored encrypted (AES-256-GCM, with `SECRETS_KEY`, which is not in the database) and never shown again. While Slack is down, the alert is tried again at each check and the page says why.

Prometheus alert rules to start from:

```yaml
- alert: ReconRunFailed
  expr: increase(recon_runs_seconds_count{outcome="failed"}[15m]) > 0
- alert: ReconBreaksAgeing
  expr: recon_breaks_ageing > 0
  for: 1h
- alert: ReconCheckStopped
  expr: time() - recon_monitor_last_check > 600
```

| Variable | Default | Meaning |
|---|---|---|
| `MANAGEMENT_PORT` | `8081` | port for health and metrics; must differ from the app's |
| `MANAGEMENT_ADDRESS` | `127.0.0.1` | `0.0.0.0` in a container (and don't publish the port outside) |
| `MONITORING_CHECKS` | `true` | `false` stops the regular check |
| `MONITORING_INTERVAL` | `1m` | time between checks |
| `BREAK_AGEING_DAYS` | `2` | trading days after its trade date before an open break is ageing |
| `SECRETS_KEY` | | encrypts the Slack addresses in the database: 32 random bytes in Base64 (`.env.example` shows how to make one). Without it, Slack can't be connected. Keep a copy |
| `APP_URL` | | where people open the app, for the links in Slack messages and invitations |
| `MAIL_HOST`, `MAIL_PORT` | , `587` | SMTP server for invitations. Until `MAIL_HOST`, `MAIL_FROM` and `APP_URL` are all set, the admin is shown the link to pass on |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | | sign-in for the SMTP server. For Gmail, an app password |
| `MAIL_FROM` | | the sender; your mail provider must allow it |

### Settings in a .env file

Every variable in this README can also go in a file named `.env` in the folder the app is started from (the project folder, or next to the jar). `.env.example` lists them all with notes; copy it to `.env` and fill in what you need. `.env` is git-ignored.

- One `KEY=value` per line, no quotes. Write backslashes twice (`C:\\data`) or use forward slashes.
- Real environment variables win over the file, so a server's secret store can override any line.
- `ENV_FILE=/path/to/file` (as a real environment variable) reads another file. The tests never read `.env`.
- `AWS_PROFILE` is the exception: the AWS SDK reads it only from a real environment variable.

### AWS credentials when the app is deployed

The credentials belong to whoever runs the server, not to the people who sign in: the companies and their users never see or enter AWS keys. All AI calls go through the server's one AWS account. In order of preference:

1. **On AWS** (EC2, ECS/Fargate, App Runner, EKS): give the server an **IAM role** allowed only `bedrock:InvokeModel` on the model (an instance profile, ECS task role, App Runner instance role, or EKS pod identity). Set no keys at all: the AWS SDK picks up the role by itself, and its credentials rotate automatically.
2. **Outside AWS:** create an IAM user allowed only `bedrock:InvokeModel` on the model, and give the app its keys as `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY`, from the platform's secret store (Kubernetes Secret, Docker secret, systemd `EnvironmentFile` readable only by the service user) or the `.env` file next to the jar. Rotate the keys, and never bake them into an image.
3. **Temporary credentials** (AWS SSO, an assumed role): also set `AWS_SESSION_TOKEN`.
4. **On your own computer:** `aws configure` once, and the app uses the default profile. Nothing goes in `.env`.

Whichever you choose, set a monthly budget alarm in AWS Billing, and keep `BEDROCK_REGION` where the model is available.

---

## If this became a product

Left out on purpose. The app does one thing from start to finish; these are what a real customer would need next.

- **Holdings files:** positions carried over from day to day, not just one day's activity. Plan: [`docs/POSITIONS-PLAN.md`](docs/POSITIONS-PLAN.md).
- **Accounts and cash:** reconciling per account, and checking amounts as well as shares.
- **Sign-in hardening:** locking an account after repeated wrong passwords (nginx already limits attempts per address), and sign-in through an external provider. See [`frontend/AUTH.md`](frontend/AUTH.md).
- **Scale:** a volume test, partitioning `trade_records` by date, and more than one app instance.
- **Operations:** a Grafana dashboard, alerts by e-mail, and an ageing limit per company.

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
├── common/          TradingCalendar (T+1), UsMarketHolidays, Decimals, error/ (exceptions, GlobalExceptionHandler)
├── config/          ReconciliationProperties (validated), TimeConfig (Clock),
│                    OpenApiConfig, SpaConfig (serves the UI, deep links), AiConfig (AI on/off: suggestions, triage)
├── connections/     ConnectionsService (each company's Slack channel and AI switch), SecretBox
│                    (encrypts secrets), SlackClient, ConnectionsController (/api/admin/connections)
├── fix/             FixFinder (which ledger changes would clear a break), FixService (approval,
│                    rerun), FixController (/api/breaks/.../fixes)
├── ingest/          TradeController, TradeSimulator, request/response types
│   └── kafka/       TradeFillListener (fills from Kafka), TradeFillMessage, KafkaIngestConfig
│                    (topics, retries, dead-letter topic)
├── ledger/          TradeEvent, TradeRecord, LedgerService, TradeRecordRepository
├── monitoring/      ReconMetrics (counters, timers), OperationsMonitor (the regular check,
│                    gauges, alerts), AlertNotifier (where alerts go), SlackAlertNotifier, MonitoringConfig
├── overview/        OverviewController (/api/overview, /api/settings)
├── profile/         ReconciliationProfile (precision, rounding, thresholds), ProfileService,
│                    ProfileController (/api/profile), request/response types
├── triage/          BreakTriageService (what is recorded), AiBreakTriager (the agent and its
│                    bounded tool loop), TriageTools (read-only tools), FillFigures,
│                    TriageController (/api/breaks/.../triage)
├── reconciliation/  ReconciliationService, ReconciliationWorker, ReconciliationRunService,
│                    RunController, PositionController, run types
└── settlement/      SettlementService (generate + faults, preview, upload), SettlementController,
                     CsvReader, SettlementCsvParser, ColumnMapping, KnownColumns (names, no AI),
                     ColumnMappingService (saved → names → AI), ColumnSuggester, AiColumnSuggester,
                     SavedColumnMapping, SettlementRecord

src/main/resources/
├── application.yml   PostgreSQL by default, AI and Kafka settings (off by default);
│                     the "h2" profile at the end of the file
└── db/migration/    V1__create_schema.sql, V2__precision_profile.sql,
                     V3__companies_users_tenancy.sql, V4__settlement_column_mappings.sql,
                     V5__trade_side_and_cancels.sql, V6__alert_reporting.sql,
                     V7__serious_break_reporting.sql, V8__invitations.sql, V9__company_connections.sql

src/test/java/com/agenticrecon/
├── breaks/          BreakClassifierTest, BreakStatusTest
├── common/          TradingCalendarTest, UsMarketHolidaysTest
├── settlement/      SettlementCsvParserTest, AiColumnSuggesterTest (a fake model, never Bedrock)
├── triage/          AiBreakTriagerTest (fake model: answers, tool-round limit), FillFiguresTest
├── ReconciliationApiTest        end to end through the HTTP API
├── TradeSideAndCancelApiTest    buys and sells net out; cancelled fills stop counting
├── SettlementImportApiTest      unfamiliar files: preview, AI suggestion (fake), confirm, remember
├── ProfileApiTest               precision profiles: validation, history, runs keep their settings
├── AuthApiTest                  sign-in, CSRF, roles, API keys, people, companies
├── InvitationApiTest            emailed links to choose a password
├── ConnectionsApiTest           each company's Slack channel and AI switch
├── TenantIsolationTest          one company never sees or changes another's data
├── RunFailureTest               failed runs are recorded and leave nothing behind
├── KafkaIngestTest              fills from Kafka: recorded once, bad ones on the dead-letter topic
├── AutomaticTriageTest          the AI's findings in the alert, its limits and failures
├── BreakTriageApiTest           AI triage (fake): note, escalation, people only, batches
├── FixApiTest                   which fixes are proposed, who may approve, what approving does
├── TriageScorecard              scores the real model; run by hand, not part of the build
├── MonitoringTest               metrics and the operations check
├── ManagementPortTest           health and metrics stay on their own port
├── OpenApiSnapshotTest          keeps frontend/openapi.json in step with the API
├── ApiTestSupport               shared helpers: sign-in, API keys, requests
├── TestcontainersConfiguration  the throwaway PostgreSQL the tests run against
└── KafkaTestcontainersConfiguration  the throwaway Kafka broker, for KafkaIngestTest only

frontend/
├── openapi.json     API contract snapshot (types are generated from it)
├── Dockerfile       the UI image; nginx.conf serves it and forwards API calls
├── AUTH.md          how sign-in, roles and API keys work
├── src/api/         typed client, React Query hooks, sign-in calls
├── src/state/       who is signed in; selected trade date
├── src/components/  layout, sign-in gate, tables, charts, break panel, badges, help boxes
├── src/pages/       Home, Tour, Dashboard, Positions, Breaks, Runs, RunDetail, Settlement,
│                    Trades, Profile, Login, Join, Forgot, Account, Connections,
│                    Companies, NotFound
└── src/lib/         decimal, precision, calendar and break-state helpers (with tests)

docs/
├── DEPLOYMENT.md     Docker, CI, deploying, backups and security
├── AGENTS.md         building an agent against the API: keys, roles, a triage loop
├── SCORECARD.md      how often the AI triage names the right cause
└── POSITIONS-PLAN.md plan for positions carried over from day to day (not built)

Dockerfile           the backend image (API only)
compose.yaml         the whole app in Docker: database, backend, UI, Kafka
compose.prod.yaml    extra settings for a public server; Caddyfile adds HTTPS
.github/workflows/   CI: all tests and both image builds on every push
.env.example         every setting, with notes; copy it to .env
```
