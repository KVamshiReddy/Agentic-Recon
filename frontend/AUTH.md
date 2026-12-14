# Sign-in: what the UI expects from the backend

The dashboard already has sign-in screens. They switch on by themselves once the
backend provides the three endpoints below. Until then, `GET /api/auth/me`
answers 404 and the app works without accounts, as before.

Recommended backend: **Spring Security with username and password, session
cookies and CSRF protection**. Spring Security can later swap the password check
for an external login provider (OIDC: Okta, Microsoft Entra, Google, Keycloak)
without changing this contract, apart from the login screen.

## Endpoints

### `GET /api/auth/me`

Who is signed in.

| Answer | Meaning to the UI |
|---|---|
| `200` with a user (below) | signed in |
| `401` | sign-in is on and nobody is signed in: show the login screen |
| `404` | sign-in is not built: run without accounts |

```json
{
  "username": "alice",
  "displayName": "Alice Ng",
  "company": { "code": "ACME", "name": "Acme Brokerage" },
  "roles": ["OPERATOR"]
}
```

### `POST /api/auth/login`

Body: `{"username": "alice", "password": "…"}`

- `200` with the same user object, and a session cookie set (`HttpOnly`, `SameSite=Lax`).
- `401` for a wrong username or password. The UI shows "Wrong username or password."
- Any other error as an RFC 7807 problem (`{status, title, detail, errors?}`), like the rest of the API.

### `POST /api/auth/logout`

Ends the session. `204` (or `200`). The UI goes back to the login screen whatever the answer.

## Every other `/api` call

- **Not signed in:** answer `401`. The UI then shows the login screen and, after
  sign-in, returns to the page the user was on. Don't redirect to an HTML login
  page: the UI needs the 401 status.
- **CSRF:** the UI reads a cookie named `XSRF-TOKEN` and sends its value in an
  `X-XSRF-TOKEN` header on every POST, PUT and DELETE. That is exactly what
  Spring Security's `CookieCsrfTokenRepository.withHttpOnlyFalse()` expects.
- **Actor:** when someone is signed in, the UI sends their `username` as the
  `actor` on break actions, settlement uploads and profile changes. The backend
  should **ignore the `actor` field and use the signed-in user instead**, so
  nobody can act under another name.
- **Company:** every query must only see the signed-in user's company. That is
  the multi-tenancy work: a `tenant_id` (company) on every table, and a
  reconciliation profile per company.

## Trying the screens before the backend exists

`frontend/mock-auth.ts` is a pretend sign-in server for the Vite dev server.
With the Spring Boot app running on port 8080:

```powershell
cd frontend
$env:MOCK_AUTH = "1"; npm run dev
```

Open http://localhost:5173 and sign in as `alice` / `password` (Acme Brokerage)
or `bob` / `password` (Zenith Crypto). Both see the same data, because the
backend does not separate companies yet. The mock is never part of the built app.

## Where the UI code is

| File | What it does |
|---|---|
| `src/api/auth.ts` | The three calls above, and what each answer means |
| `src/api/client.ts` → `apiFetch` | Sends cookies and the CSRF header; reports 401 |
| `src/state/auth.tsx` | Who is signed in, sign in / sign out |
| `src/components/AuthGate.tsx` | Sends signed-out users to `/login` |
| `src/pages/Login.tsx` | The login screen |
| `src/components/Layout.tsx` → `SignedInUser` | Name, company and Sign out in the top bar |
