# NTF-7 implementation and Sprint Review evidence

## Scope and outcome

Developer: Noah Bouffard. Branch: `feature/NTF-7-https-security`.
Initial working tree was clean; no AGENTS.md or additional contribution guide was
found in the repository or applicable ancestors. Inspected current Dockerfile,
both Compose files, Boot configuration, Auth0 SPA/JWT flow, tests, README,
environment examples and CI. No existing proxy/ingress or E2E framework existed.

Implemented Caddy HTTPS termination, canonical path/query-preserving 308 redirects,
private app/database ports, secure servlet-cookie defaults and forwarding-header
sanitization. Existing registration, roles, JWT validation, CSRF settings and
migrations are preserved. React already uses relative API URLs; no UI redesign
or authentication replacement was needed. The Dockerfile and development Compose
override did not need edits. See [architecture](architecture.md) and
[getting started](getting-started.md) for cross-platform setup.

**Ready for code review; not ready to close both Jira acceptance criteria.**
The app is running locally. No commit, push, merge or PR was performed.

## Startup and URLs

Certificates and the existing local environment are already configured on this
machine. From `C:\Users\noahb\Desktop\Notify`:

```powershell
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 180
docker compose ps
```

New clones must first follow the [mkcert and `.env` setup](getting-started.md). Upgrading a pre-HTTPS stack
may require `docker compose down` once to recreate the network, without `--volumes`.
HTTP: http://localhost:8080. HTTPS: https://localhost:8443.
Status endpoint: https://localhost:8443/api/status.
Deployment supports configured hostname and standard 80/443 with a recognized-CA
full chain/private key. Mounted certificates require external renewal.

## Acceptance verification

| Scenario | Status | Evidence and limits |
| --- | --- | --- |
| 1: Given the deployed app, HTTP redirects to HTTPS | PASS (local Compose deployment) | Request http://localhost:8080/api/status?ntf=7&value=a%20b returned 308, Location https://localhost:8443/api/status?ntf=7&value=a%20b, final 200 with application/database UP. Browser navigation redirected exactly once. Certificate CA, validity and localhost SAN validated. No actual public environment was supplied or verified. |
| 2: Given a signed-in user, session cookie has Secure and HttpOnly | BLOCKED | Current authentication is Auth0 React SDK with bearer JWTs and a stateless API. Auth0 is not configured in the local stack. No application authentication cookie name/flags can be reported for an actual signed-in user. Test-only servlet JSESSIONID is Secure=true, HttpOnly=true, SameSite=Lax, Path=/, no Domain, timeout 1800 seconds; this does not fulfill authenticated acceptance. |

Auth0 tenant cookies and JavaScript SDK helper cookies are not application-managed
servlet authentication sessions. A real sign-in/logout run requires the authorized
test account, Auth0 origins and agreement with NTF-4/NTF-21 on session requirements.

## Actual verification results

| Check | Result |
| --- | --- |
| Maven wrapper verify | 46 passed; 0 failures, errors or skips; 3 new tests |
| Database/Flyway | Real PostgreSQL Testcontainers passed; retained Compose DB has successful V1 and V20261204003944 histories |
| npm ci | Passed, 0 audit vulnerabilities reported |
| npm run lint | Passed |
| npm test | 30 passed across 3 files; 0 failed/skipped |
| npm run build | Passed; existing >500 kB chunk warning remains |
| npm run test:coverage | 30 passed |
| Playwright TypeScript check | Passed |
| Desktop Chromium | 2 executed, 2 passed, 0 failed/skipped |
| Pixel 7 Chromium emulation | 2 executed, 2 passed, 0 failed/skipped; no hardware test |
| Base + development Compose config | Both passed |
| Docker image build and stack | Passed; proxy, app and db healthy |
| Public app/database bypass | Docker inspect PortBindings={} for both; only proxy binds 127.0.0.1:8080 and :8443 |
| Forwarding spoof test | Passed against real proxy with hostile Host/Forwarded/X-Forwarded-* input |
| TLS 1.2 / 1.3 | Both negotiated with Python OpenSSL CA/hostname validation |
| TLS 1.0 / 1.1 | Both rejected by server: TLSV1_ALERT_PROTOCOL_VERSION |
| Certificate SAN | localhost, 127.0.0.1, ::1 |
| Certificate validity | 2026-12-07 23:08:49 UTC through 2029-03-07 23:08:49 UTC |
| HTTPS trust | PowerShell OS trust and strict Playwright passed without certificate-error exceptions; Python explicit local root CA passed |
| HSTS | HTTPS max-age=0 locally, absent on HTTP; no includeSubDomains/preload |
| Cookie evidence | Real embedded Tomcat Set-Cookie attributes tested; values redacted from assertions |
| GitHub Actions | Updated for TLS/E2E; runner execution pending PR approval |

The first E2E run exposed a Caddy header-operation ordering bug (2 passed/2 failed).
Sanitization was moved before reverse_proxy, preserving the assertion. Final runs
passed all 4 tests. Initial Windows curl and Git curl both failed local-CA revocation
lookup; PowerShell, Python and browsers independently validated TLS normally.
A diagnostic localhost curl run with best-effort revocation also returned 200,
but no curl trust-policy workaround is required by committed instructions.

Backend JaCoCo: lines **201/212 = 94.81%**, instructions **991/1055 = 93.93%**,
branches **32/46 = 69.57%**. SecurityConfiguration lines **42/43 = 97.67%**;
the added header setup executes in tests. Report: `notify-backend/target/site/jacoco/index.html`.
Frontend V8: lines **117/136 = 86.02%**, statements **133/164 = 81.09%**,
branches **119/150 = 79.33%**, functions **35/47 = 74.46%**.
Report: `frontend/coverage/index.html`. Proxy/Compose and browser tests are covered
by integration evidence, not application-code coverage percentages.

## Changed files

Modified: `.dockerignore`, `.env.example`, `.github/workflows/ci-cd.yml`,
`.gitignore`, `README.md`, `compose.yaml`, `frontend/package.json`,
`frontend/package-lock.json`, `frontend/vite.config.ts`, `notify-backend/pom.xml`,
`notify-backend/src/main/resources/application.yaml`, and
`notify-backend/src/main/java/com/notify/security/SecurityConfiguration.java`.

Created: `infra/Caddyfile`, `frontend/playwright.config.ts`,
`frontend/e2e/https.spec.ts`,
`notify-backend/src/test/java/com/notify/security/HttpsSessionConfigurationTests.java`,
`docs/NTF-7-pr.md` and this review file. Certificates, dependencies, reports and
temporary TLS probes are ignored and excluded from intended changes.

## Sprint Review slide

| Item | Evidence |
| --- | --- |
| Jira/story | NTF-7, US-07.2: As Sun Life, I want all traffic encrypted so client data cannot be read on the network |
| Acceptance | HTTP -> HTTPS; signed-in cookie Secure + HttpOnly. Local redirect passes; real authenticated cookie blocked. |
| Branch | feature/NTF-7-https-security |
| Proposed PR title | feat(NTF-7): Enforce HTTPS and secure session cookies |
| PR link | Not created; add link after approval |
| Git additions | 1043 |
| Git deletions | 33 |
| Files changed | 18 |
| Tiers/services affected | Caddy/deployment networking; backend servlet/security configuration; frontend test/build tooling and Vite dev proxy; CI/docs. No frontend business logic or DB schema changes. |
| E2E cases created / modified | 2 / 0; each runs on two profiles (4 executions) |
| Desktop result | Chromium: 2/2 passed; 0 failed/skipped |
| Mobile result | Pixel 7 Chromium emulation: 2/2 passed; 0 failed/skipped |
| Backend coverage | JaCoCo 94.81% lines, 69.57% branches |
| Frontend coverage | V8 86.02% lines, 79.33% branches |
| Complexity suggestion | 3/5: moderate TLS/proxy/trust-boundary and browser-test integration; no new business workflows |
| Implementation quality suggestion | 4/5: real trusted TLS, spoof-resistance and database-backed desktop/mobile tests; authenticated acceptance and public deployment still require owners |
| Known bugs introduced / Jira IDs | None known after final verification; no bug Jira IDs created. Acceptance dependencies are not invented bug tickets. |
| AI disclosure | Substantial Codex use: repository analysis, implementation, diagnostics, tests and documentation; PowerShell/Maven/npm/Docker/Playwright/Python plus official documentation browsing; no subagents, real client data or external Auth0 changes. Developer review required. |

Statistics include lockfile, documentation and unstaged new source files. They do
not include ignored generated output. Recompute if the reviewer changes the diff.

Proposed commit: `NTF-7: Enforce HTTPS and secure session cookies`.
The GitHub-ready PR description is in [NTF-7-pr.md](NTF-7-pr.md).

## Short live demonstration

1. Show branch and `docker compose ps`; only Caddy publishes ports, all three healthy.
2. Open http://localhost:8080/?ntf=7. Show the address change to HTTPS :8443 and
   usable Obituaries/Browse notices page. In Network, show the single 308 and Location.
3. Show certificate details: localhost SAN, local trusted mkcert issuer, valid dates.
   Run `Invoke-RestMethod https://localhost:8443/api/status` to show both UP.
4. State that real Auth0 sign-in/cookie acceptance is blocked locally; do not fake it.
   If the owner enables an authorized synthetic account, sign in at the HTTPS origin
   and verify authentication/logout. The present JWT flow creates no app session.
5. Show the embedded Tomcat test's Secure/HttpOnly/Lax assertions as configuration
   evidence. If a real cookie-based session is later integrated, inspect its flags
   in DevTools Storage/Application without showing or copying its value.
6. Run `npm run test:e2e` from frontend with NODE_EXTRA_CA_CERTS set per [HTTPS verification](https-security.md#https-verification-browser-tests-and-coverage).
   Show four passes and the desktop/Pixel 7 profiles; optionally open the HTML report.

## Remaining limitations

Internal app/database traffic is unencrypted. The forwarding trust boundary depends
on unpublished ports and trusted Docker networks, not container identity checks.
Public hostname, recognized certificate/renewal, Auth0 origin settings, actual
login/logout and deployed verification require the authentication/deployment owners.
Existing frontend token storage was not changed. Development-only HTTP workflows
remain available on loopback. CI was validated locally, not on GitHub runners.
No load/performance measurements or public release claims are made.

Remaining informational warnings: Vite bundle >500 kB; npm's blocked
browser-tabs-lock postinstall (not enabled; tests pass); environment color-variable
warning in Playwright; Caddy's disabled admin API and HTTP/2 unavailable on plaintext
HTTP redirect/liveness listeners. No IDE-specific inspection was available; Java,
TypeScript, ESLint and test checks passed. No warnings were hidden to change results.

Follow-up IDE review: removed the unnecessary `throws Exception` from the HTTPS
header helper and both filter-chain factory methods. Updated Hibernate from
7.4.15.Final to patched 7.4.17.Final using
Boot's shared version property, keeping Hibernate modules aligned. The
[vendor advisory](https://github.com/hibernate/hibernate-orm/security/advisories/GHSA-v5mr-59hq-7mvm)
lists this fix for CVE-2026-133442. Its MySQL/MariaDB JSON-function exploit conditions
are absent from the current PostgreSQL app; the vulnerable dependency is still
upgraded. Reload Maven in the IDE to refresh its resolved dependency inspection.
Maven also reported metadata HTTP 401 warnings from inherited optional Flyway and
Spring milestone repositories during dependency resolution; required artifacts
resolved successfully and verification passed. No repository credentials or
warning suppressions were added.
