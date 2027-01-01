# Docker, CI and deployment

How Agentic Recon is packaged, tested and put on a public address, and why it
is set up this way. For what the app does and every setting, see the
[README](../README.md).

**Status (31 December 2026):** the Docker setup, the server settings and the
backup commands have been tested on a development computer. **No server is
running**: a demo server was taken down in December to save costs. When you
follow [section 4](#4-put-it-on-a-server) again, check the HTTPS certificate
and AI inside Docker with care: neither has a confirmed test yet.

> **Demo data only.** Don't load real customer data until every item under
> [Before real customers](#before-real-customers) is done.

1. [How it fits together](#1-how-it-fits-together)
2. [Run it on your computer](#2-run-it-on-your-computer)
3. [CI: tests on every push](#3-ci-tests-on-every-push)
4. [Put it on a server](#4-put-it-on-a-server)
5. [Look after it](#5-look-after-it)
6. [Security: what is protected, and how](#6-security-what-is-protected-and-how)
7. [When something goes wrong](#7-when-something-goes-wrong)
8. [What comes next](#8-what-comes-next)

---

## 1. How it fits together

```text
On your computer                       On a public server

browser                                browser
   │ http://localhost:3000                │ https://your-domain
   ▼                                      ▼
frontend (nginx)                       caddy      HTTPS, certificates
   │ /api                                 ▼
   ▼                                   frontend (nginx)   pages, sign-in limit
backend (Spring Boot)                     ▼ /api
   ▼                                   backend (Spring Boot)
db (PostgreSQL)                           ▼
                                       db (PostgreSQL)
kafka (optional)                       kafka (off)
```

Each box is a container. They find each other by name (`backend`, `db`) on a
private Docker network. Only the top one can be reached from outside.

| File | What it is for |
|---|---|
| `Dockerfile` | builds the backend image: Maven makes the jar, then only the jar and Java 21 are kept |
| `frontend/Dockerfile` | builds the UI image: Node makes the static files, then only those and nginx are kept |
| `frontend/nginx.conf` | serves the pages, forwards `/api` to the backend, limits sign-in attempts |
| `.dockerignore`, `frontend/.dockerignore` | keep secrets (`.env`) and build output out of the images |
| `compose.yaml` | runs all the containers together |
| `compose.prod.yaml` | the extra settings for a public server, on top of `compose.yaml` |
| `Caddyfile` | HTTPS for the public server |
| `.env` | passwords and settings for this machine. Never committed |
| `.env.example` | every setting, with notes |
| `.github/workflows/ci.yml` | what GitHub runs on every push |

**Why it is built this way**

| Choice | Why |
|---|---|
| Two-stage images | Build tools stay out of the image that runs: smaller, and less to attack |
| UI and backend in separate images | Each is rebuilt only when it changes. The Maven build still makes one jar with both |
| Tests are skipped in the image build | They start containers of their own, which an image build can't. CI runs them instead |
| Neither image runs as root | A break-in gets fewer rights |
| Server settings in their own file | Your computer keeps Swagger and plain HTTP; the server can't get them by accident |
| Caddy for HTTPS | It gets and renews certificates by itself |

## 2. Run it on your computer

Needs Docker Desktop. Copy `.env.example` to `.env`, set `DB_PASSWORD` and
`ADMIN_PASSWORD` (at least 12 characters), then:

```powershell
docker compose up -d --build
```

Open http://localhost:3000 and sign in as `admin`.

| To | Run |
|---|---|
| see what is running | `docker compose ps` |
| follow the backend's log | `docker compose logs -f backend` |
| apply a code or `.env` change | `docker compose up -d --build` |
| start only Kafka, for an app run with Maven | `docker compose up -d kafka` |
| stop, keeping the database | `docker compose down` |
| stop and **delete the database** | `docker compose down -v` |

## 3. CI: tests on every push

`.github/workflows/ci.yml` runs two jobs on GitHub, at the same time:

- **Backend and frontend tests:** the same as `.\mvnw.cmd test`, plus the browser test, with a
  throwaway PostgreSQL and Kafka.
- **Docker images build:** both images still build.

Results are in the repository's **Actions** tab and on each pull request. A red
cross means don't merge or deploy; open the job to see the failing test.

To make GitHub enforce it: **Settings → Branches → Add rule** for `main`, and
require both checks to pass.

CI does not deploy anything. Updating the server is a manual step
([section 5](#5-look-after-it)).

## 4. Put it on a server

These steps use Ubuntu on AWS EC2. Any Linux server with Docker works.

### Step 1: a budget alarm

In AWS **Billing → Budgets**, create a monthly budget with an e-mail alert
before anything else. The server, its disk, its address and each AI call cost
money.

### Step 2: the server

Launch an EC2 instance with:

- **Image:** Ubuntu 24.04 LTS, 64-bit x86.
- **Size:** 4 GB of memory (such as `t3.medium`), because the images are built
  on the server.
- **Disk:** 30 GB, encrypted.
- **Firewall (security group), incoming:**

| Port | From | For |
|---|---|---|
| 22 | **your own IP address only** | SSH |
| 80 | anywhere | getting the certificate, and redirecting to HTTPS |
| 443 | anywhere | the app |

Open nothing else: not 5432, 8080, 8081 or 9092. Give the instance an **Elastic
IP**, so its address stays the same after a restart.

### Step 3: the domain

At your domain provider, add an **A record** for the name you want, such as
`recon.example.com`, pointing to the Elastic IP. Check it from your computer
before going on:

```powershell
nslookup recon.example.com
```

### Step 4: install Docker

On the server (`ssh ubuntu@your-address`):

```bash
curl -fsSL https://get.docker.com -o get-docker.sh
sudo sh get-docker.sh
sudo usermod -aG docker ubuntu
exit
```

Sign in again, then check that `docker compose version` shows 2.24 or later.

### Step 5: the code and the settings

```bash
git clone https://github.com/KVamshiReddy/Agentic-Recon.git
cd Agentic-Recon
touch .env && chmod 600 .env     # only you can read it
openssl rand -hex 24             # run twice: one password each
nano .env
```

```text
DOMAIN=recon.example.com
COMPOSE_FILE=compose.yaml:compose.prod.yaml
DB_PASSWORD=the-first-random-value
ADMIN_PASSWORD=the-second-random-value
```

`COMPOSE_FILE` makes every `docker compose` command use both files, so the
server settings can't be forgotten. Use new passwords, not the ones from your
computer, and keep a copy in a password manager.

If the repository is private, `git clone` asks for a sign-in: add a read-only
**deploy key** to the repository and clone with its SSH address.

### Step 6: start and check

```bash
docker compose up -d --build
docker compose ps
```

`backend` and `db` should show `healthy`. Kafka isn't started. Then check:

- [ ] `https://your-domain` opens with a valid certificate (padlock).
- [ ] `http://your-domain` redirects to `https`.
- [ ] You can sign in as `admin`.
- [ ] `https://your-domain/swagger-ui.html` and `/v3/api-docs` answer 404.
- [ ] Six quick wrong passwords end in "Too many sign-in attempts".
- [ ] `http://your-domain:8080`, `:8081`, `:5432` and `:9092` don't connect.

Then change the admin password under **Account & access**, and set up
[backups](#backups).

### Step 7, optional: AI

1. Create an IAM role for EC2 allowed only `bedrock:InvokeModel` on the model,
   and attach it to the instance. No keys are stored on the server.
2. Containers are one network step further from AWS's credential service, so
   set the instance's **metadata response hop limit** to 2 (EC2 → Actions →
   Instance settings → Modify instance metadata options).
3. Add `AI_CHAT_MODEL=bedrock-converse` to `.env` and run
   `docker compose up -d`.

`docker compose logs backend` should show `AI break triage is on`. AI hasn't
been tested in Docker yet.

### Step 8, optional: Slack alerts

Each company's admin connects their own channel in the app, under
**Connections**. The server needs a key to store those addresses encrypted:

```bash
echo "SECRETS_KEY=$(openssl rand -base64 32)" >> .env
docker compose up -d
```

Keep a copy of the key away from the database backups. Without it the saved
addresses can't be read, and each company has to enter its own again.

### Step 9, optional: invitation emails

New people, and those who forgot their password, get an email with a link to
choose one. Any SMTP server
with STARTTLS works, for example Amazon SES. Add its details to `.env` and run
`docker compose up -d`:

```text
MAIL_HOST=the SMTP server
MAIL_USERNAME=the SMTP user
MAIL_PASSWORD=the SMTP password; keep it secret
MAIL_FROM=an address the provider lets you send from
```

Use port 587 (the default): EC2 blocks port 25. A new SES account can only send
to addresses you have verified, until AWS lifts that limit at your request.
Without these settings the app shows each link to the admin to pass on.

## 5. Look after it

Run these in the `Agentic-Recon` folder on the server.

### Update to a new version

Check that CI is green on `main`, make a [backup](#backups), then:

```bash
git pull
docker compose up -d --build
docker compose ps
```

The app is down for up to a minute, and everyone has to sign in again because
sessions are kept in memory.

**Going back:** `git checkout <earlier commit>`, then `docker compose up -d
--build`. If the newer version changed the database (a new file in
`db/migration`), also restore the backup from before the update: database
changes aren't undone by going back.

### Backups

```bash
mkdir -p ~/backups && chmod 700 ~/backups
docker compose exec -T db pg_dump -U agentic_recon -Fc agentic_recon > ~/backups/recon-$(date +%F).dump
```

To do it every night at 02:00 and keep 14 days, run `crontab -e` and add this
as one line (cron needs `%` written as `\%`):

```text
0 2 * * * cd ~/Agentic-Recon && docker compose exec -T db pg_dump -U agentic_recon -Fc agentic_recon > ~/backups/recon-$(date +\%F).dump && find ~/backups -name 'recon-*.dump' -mtime +14 -delete
```

A backup on the same server is lost with the server. Copy the files somewhere
else too, such as a private S3 bucket.

### Restore

This **replaces** what is in the database now:

```bash
docker compose stop backend
docker compose exec -T db pg_restore -U agentic_recon -d agentic_recon --clean --if-exists < ~/backups/recon-2026-12-23.dump
docker compose start backend
```

Practise it once before you need it.

### Regular checks

- **Alerts:** `docker compose logs backend | grep ALERT` shows failed runs and
  ageing breaks.
- **Health:** `docker compose exec backend curl -s http://localhost:8081/actuator/health`
- **Disk:** `df -h`. `docker image prune` removes old images.
- **Updates, monthly:** `sudo apt update && sudo apt upgrade`, then
  `docker compose build --pull && docker compose pull --ignore-buildable && docker compose up -d`.

### Passwords

- **Admin:** change it in the app. `ADMIN_PASSWORD` is only read at the very
  first start.
- **Database:** changing `DB_PASSWORD` in `.env` alone locks the app out. First
  run `docker compose exec db psql -U agentic_recon -c '\password'`, then
  change `.env` and run `docker compose up -d`.

## 6. Security: what is protected, and how

| Risk | Protection | Where |
|---|---|---|
| Passwords read on the way | HTTPS everywhere; HTTP redirects to it | `Caddyfile` |
| Session cookie sent without HTTPS | cookies are marked `Secure` | `compose.prod.yaml` |
| Guessing passwords | 10 sign-in attempts a minute per address, after a burst of 5; then `429` | `frontend/nginx.conf` |
| Strangers reading the API description | Swagger is off, and the UI hides its links (`apiDocsEnabled` in `/api/settings`) | `compose.prod.yaml` |
| Fake trades through Kafka | Kafka is off on the server; on your computer it listens on that machine only | both Compose files |
| Reaching the database or metrics | their ports are never published | `compose.yaml` |
| Leaked secrets | `.env` is ignored by Git and Docker | `.gitignore`, `.dockerignore` |

Sign-in, roles, CSRF and data kept separate per company are part of the app:
see [`frontend/AUTH.md`](../frontend/AUTH.md).

**Known gaps**

- The sign-in limit is per address. Someone using many addresses isn't slowed
  down, and people sharing one office address share the limit. Locking an
  account after repeated failures isn't built.
- API key guesses aren't limited.
- Alerts go to the log, and to the Slack channel a company connected. Nobody is told when a company has none.
- One server, one copy of the app: if it is down, the app is down.

### Before real customers

- [ ] A full security review
- [ ] Nightly backups stored off the server, and a practised restore
- [ ] Account lockout after repeated wrong passwords
- [ ] Slack alerts set up for the company, and someone watching the channel
- [ ] The volume test
- [ ] Carried-over positions, for customers whose files hold total holdings

## 7. When something goes wrong

Start with `docker compose ps`, then `docker compose logs <service>`.

| What you see | Why, and what to do |
|---|---|
| `Set DOMAIN in .env` | `DOMAIN` is missing from the server's `.env`. |
| `dependency failed to start`, for `db` | `DB_PASSWORD` isn't set: `docker compose logs db`. |
| `password authentication failed` in the backend log | `DB_PASSWORD` changed after the database was created: see [Passwords](#passwords). |
| The browser warns about the certificate | The domain doesn't point here yet, or port 80 or 443 is closed. See `docker compose logs caddy`. |
| `502 Bad Gateway` | The backend is starting or has stopped: `docker compose logs backend`. |
| "Too many sign-in attempts" | The sign-in limit. Wait a minute. |
| Signed out after an update | Expected: sessions don't survive a restart. |
| The image build is killed or hangs | Not enough memory: use a larger server or add swap. |
| No API link in the menu | Expected on the server: Swagger is off there. |
| Sign-in fails with the server settings but no HTTPS | Cookies are sent over HTTPS only. Use `compose.yaml` alone on your computer. |

## 8. What comes next

1. Push, and check that CI passes on GitHub.
2. Deploy the demo ([section 4](#4-put-it-on-a-server)).
3. Carried-over positions ([plan](POSITIONS-PLAN.md)) and accounts.
4. Cash and amount checks, then assigning breaks, reason codes and export.
5. Volume test, `/api/v1`, and an evaluation set for the AI triage.
6. Everything under [Before real customers](#before-real-customers).
