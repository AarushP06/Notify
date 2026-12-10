[← Back to README](../README.md)

# Environment Setup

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
