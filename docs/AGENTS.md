# Building an agent against Agentic Recon

> **Built in:** the app has its own AI triage agent (see the README, *Break
> triage*). People start it from a break or the Breaks page, and the app starts it
> for a run's new serious breaks; it writes a note
> and may escalate, as the actor `agent:triage`. This page is for agents you
> build yourself, outside the app.

An agent is a program that works breaks through the same HTTP API the web app
uses. This page is what it needs to know. The full, always-current list of
endpoints and fields is the OpenAPI description at `/v3/api-docs` (browsable at
`/swagger-ui.html`); an agent framework can load tool definitions from it.

## 1. Get a key

An admin of the company creates one in the app: **Account & access → API keys →
Create a key**, or:

```bash
# as a signed-in admin (the web app does this for you)
POST /api/admin/api-keys   {"name": "triage-agent", "role": "AGENT"}
→ 201 {"key": "ark_3f9a…", "apiKey": {"id": 4, "name": "triage-agent", …}}
```

The key is shown **once**. Store it in the agent's secret settings (an
environment variable such as `RECON_API_KEY`), never in code or prompts. Only a
hash is kept on the server, so a lost key is revoked and replaced.

Give each agent its own key: revoking one then stops only that agent, and the
audit trail tells them apart.

## 2. Send it on every request

```bash
curl -H "Authorization: Bearer $RECON_API_KEY" "http://localhost:8080/api/breaks?open=true"
```

- No session, no cookies, no CSRF token: the header is all it takes.
- A wrong or revoked key gets `401` straight away.
- Everything the key sees and changes belongs to **its company only**. Ids from
  another company answer `404`, exactly like ids that don't exist.
- `GET /api/auth/me` tells the agent who it is: `{"username": "apikey:triage-agent", "roles": ["AGENT"], "company": {…}, "apiKey": true}`.

## 3. What each role may do

| | AGENT key | OPERATOR key |
|---|:-:|:-:|
| Read anything (`GET /api/**`) | ✓ | ✓ |
| Add a note to a break: `POST /api/breaks/{id}/notes` | ✓ | ✓ |
| Put a break under review: `POST /api/breaks/{id}/review` | ✓ | ✓ |
| Escalate a break: `POST /api/breaks/{id}/escalate` | ✓ | ✓ |
| Close a break: `POST /api/breaks/{id}/close` | ✗ `403` | ✓ |
| Record trades, load settlement, run reconciliation | ✗ `403` | ✓ |
| Cancel a fill: `POST /api/trades/{fillId}/cancel` | ✗ `403` | ✓ |
| Change the profile, manage people or keys | ✗ | ✗ |

**AGENT is the default for agents.** It can investigate and recommend, but a
person makes the final call on every break. Use OPERATOR keys for automated
feeds (trades, settlement files, scheduled runs), not for reasoning agents.

## 4. A triage loop

```text
1. GET  /api/settings                        precision and thresholds of this company
2. GET  /api/breaks?open=true&sort=id,asc    the work queue (paged: page, size ≤ 200)
3. for each break:
   GET  /api/breaks/{id}                     figures, category, status
   GET  /api/breaks/{id}/audit               what happened to it so far (skip if you already noted it)
   GET  /api/trades?tradeDate=…&symbol=…     the fills behind the ledger position: side BUY adds,
                                             SELL subtracts, cancelled: true no longer counts
   GET  /api/positions?tradeDate=…           ledger vs settlement for the day
   POST /api/breaks/{id}/notes               {"note": "what you found, with the figures"}
   POST /api/breaks/{id}/review | /escalate  {"note": "why"}   when it should move
```

Every note and status change is recorded in the audit trail with the actor
`apikey:<name>`, so people can see what the agent did and why. Write notes for
a person who will check your work: the figures you used and your conclusion.

## 5. Rules worth building in

- **Read the status before acting.** Status changes follow a state machine
  (`DETECTED → UNDER_REVIEW → ESCALATED → CLOSED`, …). A move it doesn't allow
  answers `409 Conflict`; re-read the break and decide again.
- **Don't repeat yourself.** Notes are not de-duplicated; check the audit trail
  for your own earlier note before adding another.
- **Errors are problem documents:** `{"status": 409, "title": "Conflict", "detail": "…", "errors": [...]}`.
  `400` lists every problem in `errors`. Retry only on network errors and `5xx`.
- **Quantities are exact decimal strings** (`"0.26392188"`). Parse them as
  decimals, never as floating-point numbers.
- **Dates** are ISO `YYYY-MM-DD` trade dates and must be trading days; leaving
  `tradeDate` out means the current trade date.

## 6. Who sees what

| Actor in the audit trail | Meaning |
|---|---|
| `system` | the engine itself (detection, auto-resolution, superseding) |
| `alice` | a person, by username |
| `apikey:triage-agent` | a program, by key name |
| `agent:triage` | the app's built-in AI triage, started by a person or, for new serious breaks, by the operations check (the note says which) |
