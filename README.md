# NOTIFY

NOTIFY (Notification of Obituary & Transfer of Information) is an External Client
Project for Sun Life Financial, developed by five Computer Science students at
Champlain College Saint-Lambert, August 2026 to May 2027 (420-N53-LA).

The planned application supports obituary matching, investigation and transfer of
confirmed information. **NTF-6 / US-01.1 establishes only the shared project and
database foundation.** Subsequent tickets add Auth0, roles, CI/CD and HTTPS.
Use synthetic development data only; never load real client information.

## Architecture

```text
Browser HTTP :8080 -> Caddy -> 308 HTTPS :8443
Browser HTTPS :8443 -> Caddy (TLS) -> Spring Boot :8080 -> PostgreSQL :5432
                                    React + /api         named volume
```

- React 19 + TypeScript + Vite, npm lockfile and ESLint.
- Existing Spring Boot 4.2.0 project, Java 21 (Temurin) and Maven Wrapper 3.10.2.
- Spring Web MVC, Bean Validation, Spring Data JPA and PostgreSQL JDBC.
- Flyway migrations; Hibernate validates the schema (`ddl-auto: validate`).
- Docker multi-stage build compiles React into the executable Spring Boot JAR.
- Compose starts `proxy` (Caddy), `app` (web UI + API) and `db` (PostgreSQL 17).
- Only Caddy publishes host ports (loopback by default). App and proxy share the
  `edge` network; app and database share the internal `notify` network.
- TLS protects browser traffic. **Caddy-to-app HTTP and app-to-PostgreSQL traffic
  are unencrypted inside Docker.** Container/host administrators are trusted.
- Auth0 handles client logins (NTF-4); the API accepts Auth0 access tokens (JWT).
- GitHub Actions builds, tests and publishes the app image (NTF-28).

There is no separate frontend server in the production stack. Java serves the UI
and API from the same origin, so the frontend uses relative `/api` URLs. The Vite
server is used only during frontend development.

## Repository structure

```text
Notify/
├── .dockerignore
├── .env.example
├── .gitattributes
├── .gitignore
├── Dockerfile
├── compose.yaml
├── compose.dev.yaml                 # optional localhost database access
├── frontend/
│   ├── package.json
│   ├── package-lock.json
│   ├── eslint.config.js
│   ├── index.html
│   ├── tsconfig*.json
│   ├── vite.config.ts
│   └── src/
│       ├── App.tsx
│       ├── App.test.tsx
│       ├── index.css
│       ├── main.tsx
│       └── test/setup.ts
└── notify-backend/
    ├── .mvn/wrapper/maven-wrapper.properties
    ├── mvnw / mvnw.cmd
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/notify/
        │   │   ├── NotifyBackendApplication.java
        │   │   └── infrastructure/StatusController.java
        │   └── resources/
        │       ├── application.yaml
        │       └── db/migration/V1__initialize_database.sql
        └── test/java/com/notify/
            ├── NotifyBackendApplicationTests.java
            └── infrastructure/StatusControllerTests.java
```

## Start from a clean clone

Required for the complete stack: **Git, Docker with Linux containers, and the Docker
Compose plugin**. Docker Desktop includes Docker Engine and Compose on Windows
and macOS. Start Docker Desktop first. Initial builds need internet access for
images and dependencies. No host Java, Maven or Node installation is required.

```sh
git clone https://github.com/AarushP06/Notify.git
cd Notify
git switch feature/NTF-7-https-security
```

After this branch is merged, use the team's shared development branch instead.
Create the local environment file on a new clone using the command for your shell.
Do not overwrite an existing `.env` containing your local settings.

Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Linux/macOS:

```sh
cp .env.example .env
```

Edit `.env`: set `POSTGRES_USER` to your local database role and `POSTGRES_PASSWORD` to a unique local development password.
The example deliberately leaves it blank; Compose rejects missing or empty
credentials. A password consisting of random letters and numbers avoids shell
and dotenv quoting differences. Keep `.env` local; Git and Docker build context
exclude it.

| Variable | Use |
| --- | --- |
| `POSTGRES_DB` | Database name; keep `notify` |
| `POSTGRES_USER` | Local database owner, example `notify_dev` |
| `POSTGRES_PASSWORD` | Required, local-only password |
| `APP_PORT` | Caddy HTTP redirect port, default `8080` |
| `HTTPS_PORT` | Caddy HTTPS host port, default `8443`; also used in redirect destinations |
| `PUBLIC_HOST` | Canonical hostname only, default `localhost`; no scheme, path or port |
| `APP_BIND_ADDRESS` | Bind address, default `127.0.0.1`; deployment may use `0.0.0.0` |
| `TLS_CERT_FILE` / `TLS_KEY_FILE` | Host PEM certificate/full chain and private key paths |
| `HSTS_MAX_AGE` | Seconds, default `0` locally; no preload or subdomain policy |
| `POSTGRES_PORT` | Host database port for the optional development override, default `5432` |

### Generate and trust a local certificate (NTF-7)

Install [mkcert](https://github.com/FiloSottile/mkcert) once. Each developer must
create their own CA and key; never share a CA private key or commit `.certs`.
The certificate SAN includes localhost, IPv4 loopback and IPv6 loopback.

Windows PowerShell (restart the terminal after installation to refresh PATH):

```powershell
winget install --id FiloSottile.mkcert --exact
# In the restarted terminal, at the repository root:
$env:TRUST_STORES = 'system'
mkcert -install
New-Item -ItemType Directory -Force .certs | Out-Null
mkcert -cert-file .certs/localhost.pem -key-file .certs/localhost-key.pem localhost 127.0.0.1 ::1
```

`TRUST_STORES=system` avoids modifying an administrator-owned Java keystore;
the application does not terminate TLS and does not need Java to trust this CA.
Windows may request permission to install the local CA. Restart browsers after
installing it. The CA lives outside the repository (`mkcert -CAROOT`).

macOS: `brew install mkcert` (also `brew install nss` if using Firefox).
On Debian/Ubuntu: `sudo apt-get install mkcert libnss3-tools`; other Linux systems
should follow mkcert's installation instructions. Then, from the repository root:

On a fresh Linux/headless machine, initialize Chromium's NSS store before
`mkcert -install` (leave an existing store intact):

```sh
mkdir -p "$HOME/.pki/nssdb"
test -f "$HOME/.pki/nssdb/cert9.db" || certutil -N --empty-password -d "sql:$HOME/.pki/nssdb"
export TRUST_STORES=system,nss
```

On either Linux or macOS:

```sh
mkcert -install
mkdir -p .certs
mkcert -cert-file .certs/localhost.pem -key-file .certs/localhost-key.pem localhost 127.0.0.1 ::1
chmod 600 .certs/localhost-key.pem
```

Private keys are read-only bind mounts into Caddy, never copied into the app
image. Missing certificate files fail startup rather than becoming directories.

Run from the repository root. Treat each command block below as independent: return to the repository root before starting another block that changes directories.

```sh
docker compose up --build -d
docker compose ps
docker compose logs -f app proxy
```

Open **http://localhost:8080**; it redirects to **https://localhost:8443**.
If upgrading an already running pre-HTTPS stack, first run `docker compose down`
(without `--volumes`) once to recreate the changed network and retain the database.
Exit log following with Ctrl+C;
containers keep running. On the first build downloads can take several minutes.
For a command that waits for readiness, use
`docker compose up --build -d --wait --wait-timeout 180`.

Verify the database-backed API.

Windows PowerShell:

```powershell
$caFile = Join-Path (mkcert -CAROOT) 'rootCA.pem'
Invoke-RestMethod https://localhost:8443/api/status
```

Linux/macOS:

```sh
curl --fail --cacert "$(mkcert -CAROOT)/rootCA.pem" https://localhost:8443/api/status
```

Expected HTTP 200 response:

```json
{"application":"UP","database":"UP"}
```

Every request executes a real PostgreSQL `SELECT 1`; the UI displays that result.
A database outage after startup returns HTTP 503 with
`{"application":"UP","database":"DOWN"}`. An unavailable application, failed
request, timeout or invalid response displays a connection error in the UI.
Click **Check again** to retry. Credentials and exceptions are not returned.
The app health check uses this endpoint, and Compose waits for the PostgreSQL
health check before starting the application.

Inspect migrations from the repository root without publishing a database port.
The output should contain version `1`, description `initialize database`, and
success `t`.

Windows PowerShell (including 5.1):

```powershell
docker compose exec -T db psql --username notify_dev --dbname notify --set=ON_ERROR_STOP=1 --command 'SELECT version, description, success FROM flyway_schema_history;'
```

This Windows example uses a chosen local username and the default database name. Replace
`notify_dev` and `notify` if you changed `POSTGRES_USER` or `POSTGRES_DB` in `.env`.
It avoids passing nested SQL quotes through a container shell.

Linux/macOS (uses the container's configured username and database):

```sh
docker compose exec -T db sh -c 'psql --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" --set=ON_ERROR_STOP=1 --command="SELECT version, description, success FROM flyway_schema_history;"'
```

## Client registration with Auth0 (NTF-4)

A visitor opens **Create account** (`/register`), a page built like the Figma
"Start / Login – client" screen, and enters first name, last name, email, password
and an optional phone number. `POST /api/clients/register` (public) validates the
details, creates the login in Auth0 through the database connection's sign-up
endpoint (`/dbconnections/signup`, no secret needed), then saves the client account
in PostgreSQL linked to the Auth0 user ID (`auth0|...`). The visitor then signs in
on Auth0's login page with the email pre-filled. Signing in loads the account from
`GET /api/clients/me` (404 means signed in but not a registered client).

Missing or invalid details return HTTP 400 with a `fieldErrors` object, which the
page shows under each field; no account is created. A password Auth0 rejects or an
email already in use is shown the same way. If Auth0 cannot be reached the API
returns 503.

Roles: an Auth0 token is a **CLIENT** unless its `https://notify.local/roles` claim
(set `AUTH0_ROLES_CLAIM` to change it) lists `EMPLOYEE` or `MANAGER`. The Auth0 Action
in `auth0/actions/add-notify-roles.js` (NTF-21) puts staff roles in that claim. A claim with no known role (a typo
like `MANGER`) gives no access at all (403). A user with several roles is shown with the
highest one (MANAGER, then EMPLOYEE, then CLIENT).

If the database fails right after Auth0 created the login, the app logs
`Orphaned Auth0 user auth0|...`. Delete that user in Auth0 (User Management > Users) so
the person can register again.

Without Auth0 settings the app still starts: the page says registration is not
configured and signed-in API calls fail. To enable it, create in an Auth0 **dev** tenant:

1. An **API** with identifier e.g. `https://api.notify.local` (the audience).
   In its Settings, turn on **Allow Offline Access** (refresh tokens keep users
   signed in across page reloads).
2. A **Single Page Application**. Under Authentication > Database, the
   `Username-Password-Authentication` connection must have sign-ups enabled and be
   enabled for this application. In its URLs tab add `https://localhost:8443` and
   `http://localhost:5173` (one per entry) to Allowed Callback URLs, Allowed
   Logout URLs and Allowed Web Origins.
   The callback URL is exactly `window.location.origin` (no extra callback path).
   Logout returns to the origin for clients and to `<origin>/sign-in` for staff
   (NTF-16), so also add `http://localhost:8080/sign-in` and
   `http://localhost:5173/sign-in` to Allowed Logout URLs. For deployment add the
   actual canonical HTTPS origin to all three lists, plus `<origin>/sign-in` to
   Allowed Logout URLs. Remove the old `http://localhost:8080` entries when the team
   no longer uses them. Dashboard changes require the Auth0 ticket owner; no external
   settings are changed by NTF-7.
3. In the application's **API Access** tab, edit the API and click **Grant Access**
   for user-delegated access. Without it Auth0 answers
   `Client ... is not authorized to access resource server`.

The team's dev tenant is `notify-team1-dev.ca.auth0.com` (Canada region).
Ask Adam for access; on localhost Auth0 shows a one-time "Authorize App" consent screen.

Then set in `.env` and rebuild (`docker compose up --build -d`):

| Variable | Use |
| --- | --- |
| `AUTH0_DOMAIN` | Tenant host only, e.g. `notify-dev.ca.auth0.com` |
| `AUTH0_CLIENT_ID` | SPA client ID (public value compiled into the frontend) |
| `AUTH0_AUDIENCE` | API identifier |

For the Vite dev server, put `VITE_AUTH0_DOMAIN`, `VITE_AUTH0_CLIENT_ID` and
`VITE_AUTH0_AUDIENCE` in `frontend/.env.local`. For an IntelliJ backend, set
`AUTH0_ISSUER_URI=https://<AUTH0_DOMAIN>/` (trailing slash), `AUTH0_AUDIENCE`,
`AUTH0_DOMAIN` and `AUTH0_CLIENT_ID` (used to create Auth0 logins).
Until Auth0 is configured, requests carrying a token fail with HTTP 500 because
the placeholder issuer cannot be reached; requests without a token get 401.

## Statistics dashboard (NTF-35)

Signed-in employees and managers can open `/statistics`. The page requests
`GET /api/statistics/overview?period=30d` by default; the 7, 30 and 90 day
buttons select `7d`, `30d` and `90d`. Clients cannot call this API.
The response uses the caller's role: employees see personal case statistics,
while managers see team-wide notices, possible matches and confirmed deaths.

The obituary, match and review tables are planned in E02/E03, so the statistics
source is temporary. `NOTIFY_STATISTICS_SOURCE=mock` is the default and returns
fixed demonstration totals for each period, with `lastUpdated` set to today's
date in `America/Toronto` and `sample: true`. Set `NOTIFY_TIMEZONE` to change
that timezone. The mock response also includes previous-period totals,
average days to close, and dated notice/match points with a fixed weekly pattern
for the overview chart. It also returns assigned and closed case totals and
series, a match-status breakdown, and funnel stages; the mock values stay
consistent across the cards and charts. The manager mock includes a sample
source collection issue; the empty source has no issue. Match quality and the
manager's Sources tab are placeholders, and
Export, Create report, Filters, and Custom are disabled until those features
are built.
The page labels these totals **Sample data**. Set
`NOTIFY_STATISTICS_SOURCE=empty` to return zero totals, `lastUpdated: null`,
`hasData: false` and `sample: false` for the empty-state view. No business tables
or migrations are needed for either source.

Set the variable in the root `.env` when using Compose, or in the IntelliJ
backend Run Configuration's environment variables. Restart the backend after
changing it. Only `mock` and `empty` are supported.

## Staff sign-in and sign-out with Auth0 (NTF-21, NTF-16)

**Sign in** (`/sign-in`, the Figma "Start / Sign in" frame, opened from **Staff sign in**):
the person enters their email and presses **Sign in**, which opens Auth0 Universal Login
with the email pre-filled (`login_hint`). The password is typed only on Auth0's page;
Notify never sees or stores it. Auth0 returns to the app with an authorization code
(PKCE), the Auth0 SDK exchanges it for tokens, and `GET /api/me` returns the name and
role. Employees and managers land on their Home page, clients on the public obituaries.
Refresh tokens kept in `localStorage` keep the session across reloads.

If Auth0 does not sign the person in (cancelled, access denied, blocked user, expired
sign-in), Auth0 returns an `error` to the app; no tokens are stored and the sign-in page
shows a short message. Wrong passwords are handled on Auth0's own page.

Staff roles come from Auth0 RBAC: create the roles `EMPLOYEE` and `MANAGER` (User
Management > Roles), assign them to staff users, and deploy the post-login Action in
`auth0/actions/add-notify-roles.js` (instructions in the file). Without it every Auth0
user is a CLIENT.

**Sign out** (the icon at the end of the staff sidebar's user panel; **Sign out** in the
public header for clients) calls Auth0's logout: the SDK deletes the cached tokens and
Auth0 ends its session, then returns staff to `/sign-in` and clients to `/`. Afterwards
protected pages show the public site (no token, `/api/me` answers 401), the API rejects
calls without a valid token (401/403), and pages restored by the Back button are
reloaded so they check the session again.

## Manage user accounts (NTF-3)

Managers open **Accounts** to create staff accounts (full name, work email, role
`EMPLOYEE` or `MANAGER`, language, permissions) and to edit them, including the role.
API: `GET/POST /api/accounts`, `GET/PUT /api/accounts/{id}` and
`GET /api/accounts/{id}/activity`, all MANAGER only.

- An invalid email, or one already used by another account (case ignored), is
  refused with a message under the Work email field (400 or 409); nothing is saved.
- Every create and change is written to the `activity_log` table (who, what, when).
- The account is created in Auth0 with a random password, and Auth0 emails the user a
  link to choose their own. The role is stored on the Auth0 user as
  `app_metadata.roles`. Auth0 changes happen in the same transaction: if Auth0 fails,
  the API returns 503 and nothing is saved.

A changed role applies at the user's **next sign-in**, when Auth0 issues a new token.
That needs a post-login Action (Actions > Library > Build Custom, trigger Login / Post
Login, then add it to the Login flow):

```js
exports.onExecutePostLogin = async (event, api) => {
  const roles = event.user.app_metadata?.roles;
  if (Array.isArray(roles) && roles.length > 0) {
    api.accessToken.setCustomClaim('https://notify.local/roles', roles);
  }
};
```

Auth0 setup: create a **Machine to Machine** application authorized for the
**Auth0 Management API** with the scopes `create:users` and `update:users`, then set
`AUTH0_MGMT_CLIENT_ID` and `AUTH0_MGMT_CLIENT_SECRET` in `.env`. Without them the API
answers 503, except in the `dev` profile, where logins are only simulated
(`AUTH0_MGMT_OFFLINE=true` by default) so accounts can be managed locally.

## Secrets and environment configuration (NTF-5)

Secrets stay in local process environments or protected deployment configuration;
Git history and browser bundles are durable and accessible to others. Both example
environment files contain names with empty assignments only. Copy the root template
using `Copy-Item .env.example .env` (PowerShell) or `cp .env.example .env`
(Linux/macOS), only when `.env` does not already exist. Fill the two required
variables. Leave optional entries blank to use the existing Compose defaults.
Never commit `.env`, private keys, shared IDE run configurations or scanner reports.

| Category | Variable names | Requirement |
| --- | --- | --- |
| Required secret | `POSTGRES_PASSWORD` | Nonblank in every backend profile, including `dev` and production |
| Required non-secret | `POSTGRES_USER` | Nonblank database role in every backend profile |
| Optional secrets | None | No unused service credentials are introduced |
| Optional database configuration | `POSTGRES_DB`, `DB_HOST`, `DB_PORT` | Defaults in application.yaml; Compose sets host/port internally |
| Environment-specific non-secret | `POSTGRES_PORT`, `APP_PORT`, `HTTPS_PORT`, `PUBLIC_HOST`, `APP_BIND_ADDRESS`, `HSTS_MAX_AGE` | Existing Compose and HTTPS defaults described above |
| Environment-specific files | `TLS_CERT_FILE`, `TLS_KEY_FILE` | Paths only; the private key contents are confidential and mounted read-only, outside the image |
| Optional Auth0 public configuration | `AUTH0_DOMAIN`, `AUTH0_CLIENT_ID`, `AUTH0_AUDIENCE`, `AUTH0_ISSUER_URI`, `AUTH0_ROLES_CLAIM` | Enable real Auth0 as described under NTF-4; issuer override is for standalone backend launches |
| Development profile only | `NOTIFY_DEV_USER_NAME`, `NOTIFY_DEV_USER_ROLE` | Used only when `SPRING_PROFILES_ACTIVE=dev`; never enable simulated users in deployment |
| Public frontend configuration | `VITE_AUTH0_DOMAIN`, `VITE_AUTH0_CLIENT_ID`, `VITE_AUTH0_AUDIENCE` | Frontend template; public SPA identifiers only |
| Local Vite server only | `VITE_API_PROXY_TARGET` | Optional API proxy URL; never include credentials in it |

IntelliJ: Run > Edit Configurations > NotifyBackendApplication > Environment
variables: set `POSTGRES_USER` and `POSTGRES_PASSWORD` and any chosen optional
settings. Keep this configuration private. Spring Boot does not load Compose's
root `.env` automatically. Use these same variable names for standalone launches;
validation checks the effective JDBC connection credentials, including secure external datasource overrides.
Ordinary Spring Boot server/profile overrides remain available. Do not set optional
backend variables to blank in the IDE; omit them to use their Spring defaults.

A Spring bean post-processor validates initialized JDBC connection details before
a connection pool or Flyway can use them. Missing, empty or whitespace-only required variables stop the
process with a non-zero exit and a message naming only the variables, for example:
`Missing required environment variable: POSTGRES_PASSWORD. Set it before starting Notify.`
Set the named variable in the environment of the process you actually launch and
restart. Compose also rejects missing/empty credentials using `${NAME:?message}`;
whitespace is rejected by the backend. Never use expanded `docker compose config`
output as evidence; use `docker compose config --quiet`.

Auth0 uses SPA sign-up and signed JWT validation. No client secret or Management
API integration exists in this checkout, including production; no such credentials
are required or supported. Production must configure the public issuer/audience
and SPA settings for the deployed tenant. If a future ticket adds a confidential
integration, add its conditional validation and tests in that ticket. Current Auth0
error logs omit provider bodies that could echo registration passwords.

Vite compiles only an explicit allowlist of the three public Auth0 values. Every
`VITE_` setting must still be treated as public. Backend passwords must never be
copied into frontend configuration, build arguments or browser storage.

Deployment administrators must inject `POSTGRES_PASSWORD` through their platform's
secret store as a runtime environment variable, and provision the mounted TLS key
through the certificate owner. Never bake secrets into Docker build arguments.
The existing GitHub workflow uses the built-in `secrets.GITHUB_TOKEN` for GHCR;
smoke tests generate and mask a fresh temporary database password per run. No new
repository secret is needed for this ticket. A future real deployment must map
its platform secret named `POSTGRES_PASSWORD` into the container environment.

Install [Gitleaks 8.30.1](https://github.com/gitleaks/gitleaks/releases/tag/v8.30.1)
locally (verify the release checksums), then from the repository root:

```powershell
python scripts/scan-secrets.py --self-test
python scripts/scan-secrets.py --history
```

These commands also work on Linux/macOS with `python3`. Use `--gitleaks <path>`
if the executable is outside PATH. The script scans a temporary snapshot of tracked
and unignored new files, so local ignored secrets and generated builds never enter
the scan. It checks template contents, private file tracking, and scanner detection
of an isolated synthetic credential; output is redacted. CI reuses the backend job
for this check. For history, Gitleaks scans all locally available refs; shallow
clones need a full fetch for a complete local-history audit. No source is uploaded.
No scanner proves absence of every possible secret; review credentials manually.

`RequiredEnvironmentStartupTests` launches actual Java main processes with isolated
environments for absent/empty/whitespace credentials and a real temporary PostgreSQL
database for successful startup. Existing SpringBootTest contexts use Testcontainers
service connections; the same validator accepts their initialized container credentials without personal dotenv files.
Subprocess tests cover production JAR exit semantics and a separate DevTools restart launch.
Main explicitly exits 1 after a logged startup failure so IDE/development launches also report failure.

For the NTF-5 browser scenario, use `python scripts/verify-secrets-e2e.py`. It builds
and starts a separate Compose project with generated credentials and available
loopback ports, reuses your trusted localhost PEM paths, runs the existing HTTPS
tests plus NTF-5 on desktop and Pixel 7 Chromium, and removes only its own temporary
containers/volume. It never reads or changes `.env` or the normal database. Docker,
Python, Node dependencies and Playwright Chromium must be available; set
`NODE_EXTRA_CA_CERTS` to your mkcert root CA for Node's HTTPS client. The frontend
build is additionally tested with synthetic backend and forbidden VITE markers.

If a genuine secret is committed, contact its service owner/repository administrator
immediately. They must revoke/rotate it and update the protected runtime configuration;
for the database coordinate the actual role-password change with the database owner.
Removing a value from the latest source does not remove it from history. Repository
administrators must coordinate any history rewrite and clone cleanup. Do not force
push or rotate another teammate's credentials yourself. Share only file, line and
commit identifiers in reports, never the credential.

## Transfer destination (NTF-24)

A manager sets where confirmed-death transfers are sent on **Transfers > Set the transfer
destination** (`/transfers/destination`): a team, a delivery method and an address.

- `GET /api/transfer-destinations/current` returns the current destination (404 if none yet).
- `POST /api/transfer-destinations` saves a new one. Only managers can call either endpoint.
- The address must match the method: a full email (`name@sunlife.com`, not `name@sunlife`)
  for **Secure email**, or `sftp://host/path` for **SFTP**. Otherwise the API returns HTTP 400
  with the format in `fieldErrors.address` and nothing is saved.
- Every save adds a row to `transfer_destination`, so past destinations are kept. Transfer
  approval should call `TransferDestinationService.destinationForTransferApprovedAt(approvedAt)`
  so a new destination only applies to transfers approved after it was saved.

To try it locally as a manager, run the backend with the `dev` profile and
`NOTIFY_DEV_USER_ROLE=MANAGER` (see `application-dev.yaml`).

### Browser (E2E) tests for NTF-4 and NTF-24

`client-registration.spec.ts` and `transfer-destination.spec.ts` run in the same isolated
stack as the support-ticket tests (see below), on desktop Chromium and Pixel 7:

```powershell
cd frontend
npm run test:e2e -- client-registration.spec.ts transfer-destination.spec.ts
```

- NTF-4: a valid registration shows "Your account is ready" and saves the client row; missing or
  invalid details return 400, mark the fields and save nothing. In this stack only, Auth0 sign-up
  is replaced by `DevIdentityProvider` (needs the `dev` profile **and**
  `NOTIFY_DEV_IDENTITY_PROVIDER_ENABLED=true`), so no real Auth0 user is created.
- NTF-24: the runner also starts `app-manager` (same image and database, dev user
  `E2E Manager`, role MANAGER) on a free loopback port. The tests save a destination and check
  the PostgreSQL row, reject an incomplete email in the page and the API, and check that a client
  gets 403 and never sees the form.

## Submit a support ticket (NTF-42 / US-06.6)

Registered, signed-in clients open **Submit a support ticket** in the client navigation
at `/support/new`. Subject and description are required (including whitespace-only
validation), with limits of 200 and 5,000 characters. Errors identify the field and
retain entered data. Successful submission displays the actual persisted ticket number.

`POST /api/support-tickets` requires the existing Auth0 CLIENT authority and a local
`client_account` matching the authenticated subject. Staff receive 403; anonymous
requests receive 401. The JSON request contains only `subject` and `description`.
HTTP 201 returns `{"ticketNumber":"SUP-000001"}`; HTTP 400 uses the existing
ProblemDetail `fieldErrors` convention. A missing local client account returns 403.
The existing stateless bearer-token security/CSRF policy is unchanged.

Flyway `V20261208120000__ntf_42_create_support_ticket.sql` adds `support_ticket`
with a client foreign key, required fields, UTC timestamp and unique database-generated
number. PostgreSQL derives `SUP-` plus the identity padded to at least six digits;
identity allocation supports concurrency and can leave gaps after failed transactions.

Milestone 2/support Figma/schema details are not present in this checkout. The endpoint
reuses the existing role matrix; the page reuses PublicShell and existing design tokens.
The field limits, generated number and minimal schema are documented MVP decisions.
No ticket lifecycle/status is added without an agreed model. Localization is not yet
implemented in the application (the EN/FR display is static), so this page follows the
existing English form convention; French remains a dependency on the team's localization work.

Run backend verification with `cd notify-backend` then `.\mvnw.cmd -B -ntp verify`.
Run frontend checks from `frontend`: `npm ci`, `npm run lint`, `npm test`,
`npm run test:coverage`, `npm run build`. Backend integration tests require Docker.

The real HTTPS browser tests use a separate PostgreSQL database and the **existing dev
authentication profile**. Never load `compose.support-test.yaml` in production.
With Docker running, Compose 2.24.4+ (for `!override`), and the trusted localhost
certificates described above available:

```powershell
cd frontend
$env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
npm run test:e2e -- support-ticket.spec.ts
# Optional individual device runs:
npm run test:e2e -- support-ticket.spec.ts --project=desktop-chromium
npm run test:e2e -- support-ticket.spec.ts --project=mobile-chromium
```

`npm run test:e2e` automatically builds and starts a unique support Compose project,
waits for healthy PostgreSQL, app and proxy containers, and removes the project on
success, failure or interruption. Its database uses tmpfs, so cleanup never deletes
development/shared volumes. The runner ignores the local `.env`, generates synthetic
database credentials, allocates free HTTP/HTTPS ports and seeds only a synthetic client.
The tests check real API responses and PostgreSQL rows for successful submission and
missing-subject rejection on desktop Chromium and Pixel 7 emulation.

Optional runner settings are `E2E_SUPPORT_ORIGIN` (HTTPS localhost origin),
`E2E_SUPPORT_HTTP_PORT`, `E2E_SUPPORT_HTTPS_PORT`, `E2E_SUPPORT_DB`,
and `TLS_CERT_FILE` / `TLS_KEY_FILE` (existing trusted localhost PEM files).
No generated Docker container name is required; SQL addresses the `db` Compose service.

Unfiltered `npm run test:e2e` also runs the HTTPS and secret regression suites against
the normal stack (`E2E_HTTP_ORIGIN` / `E2E_HTTPS_ORIGIN`, defaults 8080/8443).
Those suites require that stack and `E2E_BACKEND_SECRET_MARKER`, matching its synthetic
database password. CI provisions this stack in a unique project and uses the unfiltered
command; the support stack is provisioned and cleaned up by the same runner as locally.
## Search candidate records (NTF-44)

Anyone can search collected obituary notices by a person's name on **Search public obituary
notices** (`/search`, the header's search icon); signed-in staff can open the same page at
`/search` in the staff app. The page follows the Figma "Client / Search results" frame and its
No results, Search too short and Search unavailable states. Each result shows the name, years,
city and newspaper, and **View notice** opens the full notice (`/notices/:id`, Figma
"Client / Obituary notice").

- `GET /api/public/notices?name=…` returns `{ name, total, notices[] }`, most recent deaths first
  (at most 50 listed, `total` counts all). Every word must appear in the name, ignoring case,
  accents, hyphens and apostrophes (`celine` finds Céline, `marc andre` finds Marc-André).
  Fewer than 2 letters, or more than 100 characters, returns HTTP 400 with the reason in `detail`.
- `GET /api/public/notices/{id}` returns the full notice, or 404.
- Notices are stored in `obituary_notice`. Collecting them is NTF-48; until then, running the
  backend with the `dev` profile loads ten fictional sample notices into an empty table
  (try searching `Tremblay`, `Gagnon` or `Zzyx`). Sample data is never loaded without `dev`.
- Not in the NTF-44 MVP: the Figma filter sidebar, sort menu and pagination.

## Stop, restart and preserve data

```sh
docker compose stop             # stop containers, retain data
docker compose start            # start existing containers
docker compose restart          # restart existing containers, retain data
docker compose down             # remove containers/network, retain named volume
docker compose up -d            # recreate containers with the retained volume
```

Database files persist in the Compose-managed `postgres_data` volume. No startup
script recreates or seeds business tables. Changing database credentials in
`.env` does **not** change credentials already stored in an initialized volume;
change the PostgreSQL role password explicitly and update local configuration.

**Permanent data loss:** `docker compose down --volumes` deletes this project's
local database volume and all its data. Only use that command when you
deliberately want an empty database. Normal stopping and restarting do not need it.
Do not run Docker volume pruning as a troubleshooting step.

## Local database permissions

The supplied Docker Compose database configuration is **for local development
only**. The PostgreSQL image creates `POSTGRES_USER` as a bootstrap superuser.
The application currently uses that same account for database access and Flyway
migrations to keep local setup simple.

Before production deployment, configure **separate restricted application and
migration accounts**. The application account should have only the permissions
needed for runtime queries. The migration account should have the permissions
needed to manage the application's schema, without PostgreSQL superuser access.
Bootstrap/admin credentials must remain separate from application credentials.
This production account setup belongs to the team's security and deployment
work; NTF-6 does not implement it.

## Develop the backend in IntelliJ

Additional tools: Java 21 (Eclipse Temurin recommended), IntelliJ IDEA and Docker.
Use the committed Maven Wrapper; a separate Maven installation is unnecessary.

1. Stop the containerized entry point and application to free port 8080:
   `docker compose stop proxy app`.
2. Start PostgreSQL with opt-in, loopback-only port publishing:
   `docker compose -f compose.yaml -f compose.dev.yaml up -d db`.
   If an existing database container is recreated to add the port, its volume is
   retained.
3. Open `notify-backend/pom.xml` as a Maven project. Select Java 21 for both the
   project SDK and Maven runner. Configure Maven to use the wrapper.
4. Run `com.notify.NotifyBackendApplication`. In its Run Configuration,
   set `POSTGRES_USER`, `POSTGRES_PASSWORD`, and `POSTGRES_DB=notify`
   to match your root `.env`. Do not share a Run Configuration with secrets.
   Spring Boot does not automatically load the root Compose `.env`.
5. The backend defaults to `DB_HOST=localhost` and `DB_PORT=5432`.
   If you changed `POSTGRES_PORT`, set `DB_PORT` to that value in IntelliJ.
   Compose explicitly uses `DB_HOST=db`, `DB_PORT=5432`.

Alternatively, set the variables from step 4 in your terminal before running the
backend. PowerShell uses `$env:NAME = 'value'`; Linux/macOS shells use
`export NAME='value'`. Use the values from your local `.env`, including its
password; do not commit terminal scripts containing credentials.

From the repository root, on Windows PowerShell:

```powershell
cd notify-backend
.\mvnw.cmd spring-boot:run
```

From the repository root, on Linux/macOS:

```sh
cd notify-backend
./mvnw spring-boot:run
```
The IDE/terminal backend serves the API. Use Vite below for the UI; compiled
frontend files are embedded automatically during the Docker build only.

## Develop the frontend

Install **Node.js 24 LTS** (includes npm), then:

```sh
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. Run the IntelliJ backend on port 8080 alongside it.
Vite proxies `/api` to `http://localhost:8080`; no CORS configuration is needed.
This is an explicitly local HTTP development workflow, not the deployment entry
point or the HTTPS acceptance environment. The IDE backend binds to loopback and
ignores forwarding headers. To use the containerized HTTPS API instead, configure
the Vite proxy and Node CA trust before `npm run dev`:

```powershell
$env:VITE_API_PROXY_TARGET = 'https://localhost:8443'
$env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
npm run dev
```

Linux/macOS: `VITE_API_PROXY_TARGET=https://localhost:8443 NODE_EXTRA_CA_CERTS="$(mkcert -CAROOT)/rootCA.pem" npm run dev`.
The UI checks the connection on load and on retry, with a five-second timeout.

## Tests and build checks

Backend tests require **Java 21 and a running Docker daemon**. Testcontainers
creates an isolated, temporary PostgreSQL 17 container and cleans it up; it never
uses your Compose database or credentials. Tests fail if Docker is unavailable
instead of silently skipping database verification.

From the repository root, on Windows PowerShell:

```powershell
cd notify-backend
.\mvnw.cmd -B -ntp verify
```

From the repository root, on Linux/macOS:

```sh
cd notify-backend
./mvnw -B -ntp verify
```

The Unix wrapper is tracked as executable (`100755`), and `.gitattributes`
keeps it LF-terminated. When updating or replacing it from Windows, preserve the
Git executable bit with `git update-index --chmod=+x notify-backend/mvnw` after
staging it from the repository root.

Tests cover application startup, real PostgreSQL queries, applied Flyway history,
the status endpoint, and safe HTTP 503 responses for query failures. There is no H2.

```sh
cd frontend
npm ci
npm run lint
npm test
npm run build
```

Frontend tests cover pending/connected states, a database outage, backend failure,
retry, unexpected responses and safe handling of server errors. The build runs
TypeScript checks and creates production output. Do not commit `dist`,
`node_modules`, `target`, logs or `.env`.

### HTTPS verification, browser tests and coverage

Keep the HTTPS Compose stack running. These commands validate the certificate;
do not add `-k`, disable browser TLS validation or set `NODE_TLS_REJECT_UNAUTHORIZED=0`.

Windows PowerShell, from the repository root:

```powershell
$caFile = Join-Path (mkcert -CAROOT) 'rootCA.pem'
curl.exe -I 'http://localhost:8080/api/status?ntf=7&value=a%20b'
Invoke-WebRequest -UseBasicParsing 'https://localhost:8443/api/status?ntf=7&value=a%20b' | Select-Object StatusCode, Headers
certutil -dump .certs/localhost.pem
docker compose port app 8080
docker compose port db 5432
cd frontend
$env:NODE_EXTRA_CA_CERTS = $caFile
npx playwright install chromium
npm run test:e2e -- https.spec.ts
```

Expected: HTTP **308**, Location
`https://localhost:8443/api/status?ntf=7&value=a%20b`, then HTTPS **200**.
The two `compose port` commands should report no published port in default mode
(they may exit nonzero because nothing is published). `compose.dev.yaml` only
publishes PostgreSQL on loopback for IDE development.

The HTTPS PowerShell examples use normal Windows certificate trust after
`mkcert -install`, without a certificate-validation callback or bypass. Windows
Schannel curl (including some Git for Windows builds) can fail with "revocation
status is unknown" because this local mkcert CA has no online revocation service.
Use the trusted PowerShell client above and the strict browser tests. Do not
change production revocation policies to accommodate a development CA.

Linux/macOS equivalents:

```sh
curl -I 'http://localhost:8080/api/status?ntf=7&value=a%20b'
curl --fail --cacert "$(mkcert -CAROOT)/rootCA.pem" -i https://localhost:8443/api/status
openssl x509 -in .certs/localhost.pem -noout -dates -ext subjectAltName
cd frontend
npx playwright install chromium
NODE_EXTRA_CA_CERTS="$(mkcert -CAROOT)/rootCA.pem" npm run test:e2e -- https.spec.ts
```

Playwright runs two NTF-7 test cases on **desktop Chromium** and **Pixel 7 Chromium
emulation** (four executions). Assertions cover one HTTP redirect, canonical HTTPS
destination, UI navigation, real database-backed API access, secure context, no
insecure subrequests, path/query preservation, forwarding-header spoof resistance
and security headers. There is no mobile hardware claim or mocked proxy. Node's
API client needs `NODE_EXTRA_CA_CERTS`; Chromium needs the installed OS/NSS CA.
On Linux, install `libnss3-tools` before `mkcert -install`. Test reports and traces
are ignored. With non-default ports/origin, set `E2E_HTTP_ORIGIN` and
`E2E_HTTPS_ORIGIN` to the actual origins without trailing slashes.

Backend: `./mvnw verify` (Windows `.\mvnw.cmd -B -ntp verify`) now generates
`notify-backend/target/site/jacoco/index.html`. From `frontend`, run
`npm run test:coverage` for `coverage/index.html` and `coverage/coverage-summary.json`.
Coverage reports measure application code, not Caddy or browser test logic.

### Authentication cookies and HTTPS trust boundary

NTF-4 uses the Auth0 React SDK, JWT bearer headers and a **stateless API**.
There is currently **no application-managed authentication session cookie**.
The existing SDK token-cache choice is unchanged. Auth0's own cookies are on the
tenant domain and are controlled by Auth0, not by the servlet configuration.
NTF-7 must not create a dummy login cookie to claim Scenario 2 passes.

Servlet session defaults are `Secure`, `HttpOnly`, `SameSite=Lax`, `Path=/`, with
no Domain attribute and the existing 30-minute timeout. Lax supports top-level
OAuth GET callbacks; a future cross-site POST callback needs a separate review.
A test-only endpoint verifies actual embedded Tomcat Set-Cookie serialization,
without adding a production login or altering CSRF. Real signed-in cookie
verification remains **BLOCKED** on agreement with NTF-21/NTF-4 about whether an
application session is required. Existing API CSRF and role policies are preserved.

After a cookie-based authenticated flow exists, sign in with an authorized
synthetic account over HTTPS. In browser DevTools > Application/Storage > Cookies,
inspect the application cookie name (normally `JSESSIONID`) and confirm Secure,
HttpOnly and SameSite=Lax, then verify logout invalidates it. Do not copy cookie
values into evidence. SDK JavaScript helper cookies are not authentication
sessions and must not be made HttpOnly by this ticket.

Caddy replaces `Host`, strips `Forwarded` and all client `X-Forwarded-*` headers,
then supplies canonical HTTPS host/port/protocol and the connecting client IP.
Spring's forwarded-header handling is enabled **only in Compose**. Its trust
boundary relies on unpublished app ports and trusted Docker networks; do not
publish app port 8080, attach untrusted containers or expose a second proxy path.
There is no IP-based authentication between containers. Existing Spring Security
headers remain, with Referrer-Policy added. HSTS is HTTPS-only, locally `max-age=0`,
without includeSubDomains or preload.

### Deployment TLS requirements and scope

Caddy was chosen over Nginx (more explicit TLS plumbing) and native Spring TLS
(additional HTTP connector/keystore handling) because one small config can handle
TLS, redirection and a shared React/API origin. Mounted PEMs support an existing
platform/CA without assuming a public domain or introducing ACME infrastructure.
See [Caddy TLS](https://caddyserver.com/docs/caddyfile/directives/tls),
[proxy headers](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy)
and [Spring Boot 4.2 properties](https://docs.spring.io/spring-boot/appendix/application-properties/index.html).

For a deployment, obtain a recognized CA certificate for the actual hostname
using the deployment platform or an approved CA process. Set `PUBLIC_HOST` to
that hostname, `APP_BIND_ADDRESS=0.0.0.0`, `APP_PORT=80`, `HTTPS_PORT=443`, and
`TLS_CERT_FILE`/`TLS_KEY_FILE` to protected host files (full certificate chain plus
private key). Keep keys outside Git and the image, restrict host permissions and
renew them through the certificate owner. Recreate `proxy` after replacing mounted
certificate files: `docker compose up -d --force-recreate proxy`. This implementation
does not automatically renew mounted certificates. Permit only public TCP 80/443;
keep app and database unpublished. TLS is restricted to 1.2 and 1.3.

After validating deployment and renewal, the owner may opt into `HSTS_MAX_AGE=3600`
and gradually increase it; it affects all ports of the hostname. Do not enable
preload or includeSubDomains without a separate domain-wide review. Production
database accounts/secrets (NTF-6 dependencies), Auth0 origin changes (NTF-4/NTF-21)
and deployed certificate provisioning (NTF-28/deployment owner) remain coordinated
work. Publishing an image to GHCR is not a deployed HTTPS environment; no
production TLS verification is claimed.

From the repository root:

```sh
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 180
```

The Docker image build skips backend tests because it does not mount the host
Docker daemon. Run Maven tests separately as above.

## CI/CD pipeline

`.github/workflows/ci-cd.yml` (NTF-28) runs on pushes to `main` and on pull requests to
`main`, using the same commands as above:

1. **Frontend** - `npm ci`, lint, unit tests and build.
2. **Backend** - `./mvnw verify` (tests use Testcontainers on the runner's Docker).
3. **Smoke test** - generates a trusted localhost certificate, builds the image,
   starts Compose, checks HTTP/HTTPS `/api/status`, and runs desktop/mobile E2E.
4. **Deploy** - only on `main` and only if all earlier jobs pass: publishes the
   image to `ghcr.io/aarushp06/notify` tagged `latest` and with the commit SHA.

If any step fails, later jobs are skipped, so nothing is deployed, and the run
summary lists which job failed. GitHub also emails the person who pushed.

## Database migrations

Migrations live in
`notify-backend/src/main/resources/db/migration`. Flyway applies them before JPA
initializes, and records checksums in `flyway_schema_history`.

- `V1__initialize_database.sql` deliberately executes only `SELECT 1` to establish
  migration history. NTF-6 defines no business tables or placeholder entities.
- For new migrations use **`V<UTC yyyyMMddHHmmss>__ntf_<ticket>_<description>.sql`**,
  e.g. `V20261203143000__ntf_42_create_obituary_record.sql`.
- Coordinate timestamps in the PR to prevent duplicate versions. Rebase against
  the target branch before merging and ensure each new version is higher than
  all merged migrations. Rename pending, unapplied migrations if needed.
- Never edit, delete or rename a migration already applied to a shared database.
  Add a new migration for corrections; do not use Flyway repair to hide changes.
- Flyway out-of-order execution stays disabled. If a local branch applied a later
  migration, coordinate a forward migration or use a separate local database for
  that branch rather than deleting a shared database.
- Add the migration and matching JPA mappings in the same feature. Hibernate uses
  schema validation; it must not create or update the schema automatically.
- Use only synthetic data. No business schema or seeds are assumed by this ticket.

## Troubleshooting

- **Docker daemon unavailable:** start Docker Desktop, select Linux containers,
  and verify `docker info`. On Windows, ensure WSL 2 is enabled for Docker.
- **Build download failure:** check internet, VPN/proxy and Docker Hub access;
  rerun the build. Do not commit locally cached dependencies.
- **Missing password:** copy `.env.example` to `.env` and fill the password.
  Run Compose from the repository root. Avoid printing `docker compose config`
  into shared logs because it includes resolved credentials; use `--quiet`.
- **App cannot connect:** inspect `docker compose ps` and
  `docker compose logs app db`. Container hostname must be `db`; an IDE backend
  must use `localhost` with the development override. Existing volumes keep their
  original credentials.
- **Port 8080/8443 busy:** stop the other process/container or set `APP_PORT=8081`
  and/or `HTTPS_PORT=8444` in `.env`, then run `docker compose up -d`.
  The canonical redirect and proxy headers use HTTPS_PORT. Update Auth0 allowed
  origins, E2E origins and the Vite HTTPS proxy target when changing it.
- **Certificate untrusted:** run `mkcert -install`, restart the browser and verify
  the mounted certificate SAN matches PUBLIC_HOST. For Node API clients set
  NODE_EXTRA_CA_CERTS before starting the process. On Windows use
  TRUST_STORES=system if Java's protected cacerts store rejects mkcert. Never
  work around this with permanent validation exceptions.
- **Redirect loop/wrong origin:** use the configured HTTPS_PORT and PUBLIC_HOST;
  confirm only proxy publishes ports and `SERVER_REQUEST_HEADER_FORWARDED_STRATEGY`
  is `framework` for the Compose app. Check `docker compose logs proxy app`.
  Do not add another proxy without reviewing the forwarding trust boundary.
- **Port 5432 busy in IDE mode:** set `POSTGRES_PORT=5433`, recreate `db` with both
  Compose files, and set `DB_PORT=5433` in IntelliJ. Default full-stack Compose
  does not publish any database port.
- **Port 5173 busy:** stop the other Vite process or use
  `npm run dev -- --port 5174`.
- **Flyway validation failure:** check for changed or duplicate migrations and
  reconcile with teammates. Do not delete volumes or change applied checksums.
- **Status says database unavailable:** check database health/logs and credentials,
  then retry. Startup migration/connection failures prevent application startup;
  the endpoint handles database outages after a successful startup.

## Team 1

Aarush Patel, Ryan Liautaud, Noah Bouffard, Adam Benikhlef and Nathan Toko.
Supervisor: Patrice Liautaud.
Milestone 2 documents, domain diagrams and Figma designs will be added under
`docs/` by the team.
