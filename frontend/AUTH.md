# Sign-in and access

How the web app and the backend handle accounts. For programs and agents, see
[`docs/AGENTS.md`](../docs/AGENTS.md).

## Who can sign in

- **Companies** are the customers of the platform. Every trade, settlement, run,
  break, audit entry and profile belongs to one company, and every query is
  limited to the caller's company.
- **People** belong to one company and sign in with a username (unique across the
  platform) and password (at least 12 characters, stored as a BCrypt hash).
- **Roles:** `ADMIN` (everything, plus the profile, people and API keys of their
  company), `OPERATOR` (record trades, load settlement, run, work and close
  breaks). API keys have `AGENT` or `OPERATOR`. ADMIN includes OPERATOR, which
  includes AGENT.
- **The platform admin** (the first person, created at the first start) can also
  create companies, on the **Companies** page.

## Invitations

An admin adds a person with their email; the platform admin does the same for a
new company's first admin. The person gets a link to choose their own password
(`/join#<secret>`), so nobody else ever knows it.

- The link works once, for 3 days. A new one replaces it.
- Only a SHA-256 hash of the secret is stored. It comes after the `#`, which
  browsers don't send, so it stays out of server logs.
- If email isn't set up (`MAIL_HOST`, `MAIL_FROM`, `APP_URL`) or sending fails,
  the admin is shown the link once, to pass on privately.
- **Send link** also helps someone who forgot their password. Their old password
  works until they choose the new one. The audit trail records every link.

## Forgotten passwords and email

**Forgot password?** on the sign-in page emails the person a link that works for
an hour. The answer is always the same, so it doesn't show which usernames
exist, and asking again within 5 minutes sends nothing. It needs an email on the
account: everyone can set their own under **Account & access**, with their
password.

## First start

When the database has no users, the app creates the platform admin in the
`DEFAULT` company, which also owns any data recorded before sign-in existed:

- username: `ADMIN_USERNAME`, default `admin`
- password: `ADMIN_PASSWORD`, or, if that is not set, a random password written
  to the application log once. Sign in and change it on the **Account** page.

## Endpoints

| | |
|---|---|
| `POST /api/auth/forgot` | `{"username"}` → always `204` |
| `PUT /api/auth/email` | `{"email","currentPassword"}` → `204` |
| `GET /api/auth/me` | `200` who is signed in, `401` nobody |
| `POST /api/auth/login` | `{"username","password"}` → `200` user and a session cookie (`HttpOnly`, `SameSite=Lax`); `401` wrong password or disabled account |
| `POST /api/auth/logout` | `204`, ends the session |
| `POST /api/auth/password` | `{"currentPassword","newPassword"}` → `204`; the person's other sessions end |
| `/api/admin/users`, `/api/admin/api-keys` | people and keys of the admin's company (ADMIN) |
| `/api/admin/companies` | companies and who their admins are (platform admin) |
| `POST /api/auth/invite/check`, `POST /api/auth/invite/accept` | who a link is for; choose a password with it. No sign-in needed |
| `POST /api/admin/users/{username}/invite`, `POST /api/admin/companies/{code}/admins/{username}/invite` | send a new link |

The user object: `{"username", "displayName", "company": {"code", "name"}, "roles": ["ADMIN", "PLATFORM_ADMIN"?], "email": null, "apiKey": false}`.

## Browser rules

- **Not signed in:** every `/api` call answers `401` with a problem document,
  never a redirect. The app then shows `/login` and returns to the page
  afterwards.
- **CSRF:** the server sets an `XSRF-TOKEN` cookie; the app copies it into an
  `X-XSRF-TOKEN` header on every POST, PUT and DELETE. A new token is issued at
  sign-in. Requests with an `Authorization` header (API keys) need no token.
- **Who acted** is always the signed-in person or key. Requests carry no
  `actor` field, so nobody can act under another name.
- **Sessions** end after 8 hours without a request (`server.servlet.session.timeout`).
  They live in memory, so a restart signs everyone out.

## Where the code is

| Backend (`com.agenticrecon.auth`) | |
|---|---|
| `SecurityConfig` | which role may call what, CSRF, 401/403 answers |
| `AuthController` | the `/api/auth` endpoints |
| `ApiKeyAuthenticationFilter`, `ApiKeyService` | `Authorization: Bearer ark_…` |
| `UserService`, `CompanyService`, `AdminController`, `CompanyController` | people, companies, admin endpoints |
| `InviteService`, `InviteMailer` | links to choose a password, and the email |
| `SignedInUser` | the caller, as controllers receive it (`companyId()`, `actor()`) |
| `BootstrapAdmin` | the first platform admin |

| Frontend (`frontend/src`) | |
|---|---|
| `api/auth.ts` | the calls above, and role helpers |
| `api/client.ts` → `apiFetch` | sends cookies and the CSRF header; reports 401 |
| `state/auth.tsx` | who is signed in, sign in / sign out |
| `components/AuthGate.tsx`, `pages/Login.tsx` | sends signed-out people to the login screen |
| `pages/Join.tsx`, `components/invite.tsx` | choosing a password with a link; sending one |
| `pages/Account.tsx`, `pages/Companies.tsx` | password, people, API keys, companies |

## Not built yet

- Locking an account after repeated wrong passwords. In Docker, nginx limits
  sign-in attempts per address (`nginx.conf`); the app itself doesn't.
- Signing in through an external provider (Okta, Microsoft Entra, Google).
  Spring Security can add that later without changing these endpoints.
- Sessions shared between several app instances (Spring Session with JDBC or Redis).
