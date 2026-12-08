# NTF-5 implementation and Sprint Review evidence

Verified locally on December 8, 2026 (America/Toronto).
Project NOTIFY; client Sun Life Financial; Champlain College Saint-Lambert;
developer Noah Bouffard. Sprint 1, MVP, due December 9, original estimate four hours.

## Outcome and runtime design

US-07.1: As a developer, I want passwords and keys kept in environment variables so
that they are never committed to the repository.

One `DatabaseSecretsConfiguration` bean post-processor validates initialized
`JdbcConnectionDetails` before the datasource pool or Flyway consumes them.
Username and password must be present and nonblank. The error reports names only,
including multiple missing names. Empty placeholder defaults permit this clear
validation message; they cannot start a usable application with default credentials.
The same mechanism supports standalone launches, Compose, IDE runs, and initialized
Testcontainers service connections. Main explicitly exits 1 after a logged startup
failure, including DevTools launches that otherwise swallow exceptions. No new dependency was required.

Auth0's current public SPA sign-up and asymmetric JWT resource-server architecture
requires no confidential client secret. No Management API integration exists.
Development simulation remains profile-controlled. Existing roles, login/logout
code, API policies and HTTPS configuration are preserved. Provider error logs no
longer contain response bodies or exception messages that could echo user input.

## Environment inventory (names only)

| Category | Names |
| --- | --- |
| Required secret | POSTGRES_PASSWORD |
| Required non-secret | POSTGRES_USER |
| Optional secrets | None currently used |
| Optional database configuration | POSTGRES_DB, DB_HOST, DB_PORT |
| Environment-specific Compose/network settings | POSTGRES_PORT, APP_PORT, HTTPS_PORT, PUBLIC_HOST, APP_BIND_ADDRESS, HSTS_MAX_AGE |
| Environment-specific file paths | TLS_CERT_FILE, TLS_KEY_FILE |
| Optional Auth0 public configuration | AUTH0_DOMAIN, AUTH0_CLIENT_ID, AUTH0_AUDIENCE, AUTH0_ISSUER_URI, AUTH0_ROLES_CLAIM |
| Development profile | NOTIFY_DEV_USER_NAME, NOTIFY_DEV_USER_ROLE |
| Public frontend | VITE_AUTH0_DOMAIN, VITE_AUTH0_CLIENT_ID, VITE_AUTH0_AUDIENCE |
| Vite dev server | VITE_API_PROXY_TARGET |
| Existing platform/profile overrides | SPRING_PROFILES_ACTIVE, SERVER_ADDRESS, SERVER_REQUEST_HEADER_FORWARDED_STRATEGY, NOTIFY_SECURITY_HSTS_MAX_AGE |
| CI authentication | GITHUB_TOKEN (GitHub-provided token referenced through secrets.GITHUB_TOKEN) |
| Test harness only | E2E_HTTP_ORIGIN, E2E_HTTPS_ORIGIN, E2E_BACKEND_SECRET_MARKER, NODE_EXTRA_CA_CERTS |

TLS_KEY_FILE names a path, not the key itself; its contents stay private and are
mounted read-only. Public Auth0 configuration is optional locally, required to use
real Auth0, and must be configured for deployment. No client/Management API secret
is invented. The root example and frontend example list names only. See README
for defaults, IntelliJ setup and production injection responsibilities.

## Redacted audit

| Finding | Path and location | Resolution/classification |
| --- | --- | --- |
| Database secret already externalized | notify-backend/src/main/resources/application.yaml:8 | Retained environment reference; added runtime nonblank validation |
| CI used a fixed database fixture | .github/workflows/ci-cd.yml, original line 79 | Replaced with generated masked per-run value; historical fixture was not a real external credential |
| Provider errors could echo registration input | notify-backend/src/main/java/com/notify/client/Auth0IdentityProvider.java:81 and :98 | Omitted raw provider bodies/messages; regression tests verify non-disclosure |
| Vite's default prefix allowed accidental extra public variables | frontend/vite.config.ts:10; frontend/src/auth0Config.ts:4 | Explicit three-variable public allowlist; synthetic forbidden-VITE build check |
| Example included populated non-secret defaults | .env.example:1 | Converted every assignment to names only; defaults documented in README |
| Private local environment/TLS files | .env, .certs/localhost-key.pem | Already ignored; kept local, unchanged, absent from intended source scan and Docker context rules |
| Mock credentials in tests | Existing registration/role tests | Generated where changed; remaining mock-only token labels cannot authenticate to real services |

No genuine hardcoded service credential or private key was identified in the final
source. Gitleaks 8.30.1 scanned all tracked/intended files with full redaction and no
allowlist. Its executable checksum matched the official release. The synthetic
scanner detection/redaction and template/private-file policy tests passed.

The non-shallow local history has 28 reachable commits. Gitleaks scanned 21 non-merge
commits (approximately 414 KB) with no leaks found. An additional in-memory exact
comparison of the ignored local secret against history patches found zero matches.
No credential values were printed or uploaded. No history was rewritten. A future
genuine finding requires owner revocation/rotation and administrator-coordinated
history cleanup; deleting current source alone does not remove historical exposure.

## Acceptance verification

| Jira scenario | Status | Actual evidence |
| --- | --- | --- |
| 1: no secrets in repository; names-only example | PASS | Redacted Gitleaks source/history scans; repository credential/private-file tests; both templates verified empty; Git check-ignore confirms local env/keys/IDE exclusions; all frontend output bytes and browser responses/storage exclude generated backend markers |
| 2: missing required secret stops startup and names variable | PASS | Actual main subprocesses plus packaged image attempts; omitted/empty/whitespace password all rejected; Docker process exit 1; error names POSTGRES_PASSWORD; configured markers absent from logs |

Packaged-image results, independent of Compose interpolation:

| POSTGRES_PASSWORD condition | Process exit | Result |
| --- | --- | --- |
| Omitted | 1 | Startup rejected |
| Empty | 1 | Startup rejected |
| Whitespace only | 1 | Startup rejected |

Sanitized error for each:

```text
Missing required environment variable: POSTGRES_PASSWORD. Set it before starting Notify.
```

The valid-secret main-process integration test reached HTTP readiness and returned
application/database UP from real PostgreSQL. Multiple omitted credentials are named
together. Missing and blank credentials fail before connection-pool/migration work.

## Test results

| Area | Command / verification | Actual result |
| --- | --- | --- |
| Backend | Windows Maven wrapper verify | 77 tests; zero failures/errors/skips |
| Frontend dependencies | npm ci | Passed; zero vulnerabilities reported |
| Frontend lint | npm run lint | Passed |
| Frontend unit tests | npm test | 30 passed across 3 files |
| Frontend production build | npm run build | Passed, including synthetic marker build |
| Frontend coverage | npm run test:coverage | 30 passed; 86.02% lines, 81.09% statements, 80% branches, 74.46% functions |
| Desktop Chromium | Playwright desktop-chromium | 3/3 passed, including new NTF-5 case |
| Mobile browser profile | Playwright Pixel 7 mobile-chromium | 3/3 passed, including new NTF-5 case |
| Docker | Isolated build, quiet Compose validation, runtime failures, health/readiness | Passed |
| Docker build context | Scratch export inspected for dotenv, key material, Git metadata and generated files | All excluded |
| Data preservation | Existing project containers/volume inspected after tests | Original three containers healthy; notify_postgres_data retained; .env timestamp unchanged |
| Scanning | Gitleaks snapshot/history and self-test; repository policy tests | Passed, no detected leaks |
| Git review | Diff whitespace check and index review | Passed; no agent staging, commit or push performed |

Backend coverage: JaCoCo 94.69% (214/226) lines; 77.59% (45/58) branches. JaCoCo measures the Maven test JVM; standalone
child JVM and Docker execution are not instrumented. Frontend coverage is unit-test
coverage, not browser coverage. Physical mobile devices and mobile Safari were not run.

The isolated Docker project used generated credentials, separate available ports,
the existing trusted localhost certificate, and a new temporary volume. Only that
randomly named project's resources were removed. The final Docker run passed all
six browser executions and checked backend-marker exclusion from stack logs and
image metadata/history. The host frontend build checked every emitted file for both
backend and forbidden VITE markers. Existing Compose files and Dockerfile needed no
credential-handling changes beyond their already-correct required-variable/runtime design.

## Change manifest

Created:

- frontend/.env.example
- frontend/e2e/secrets.spec.ts
- notify-backend/src/main/java/com/notify/security/DatabaseSecretsConfiguration.java
- notify-backend/src/test/java/com/notify/security/DatabaseSecretsConfigurationTests.java
- notify-backend/src/test/java/com/notify/security/RepositorySecretsTests.java
- notify-backend/src/test/java/com/notify/security/RequiredEnvironmentStartupTests.java
- scripts/scan-secrets.py
- scripts/verify-secrets-e2e.py
- docs/NTF-5-pr.md
- docs/NTF-5-review.md

Modified:

- .dockerignore
- .env.example
- .github/workflows/ci-cd.yml
- .gitignore
- README.md
- frontend/src/RegisterPage.test.tsx
- frontend/src/auth0Config.ts
- frontend/vite.config.ts
- notify-backend/src/main/java/com/notify/client/Auth0IdentityProvider.java
- notify-backend/src/main/java/com/notify/NotifyBackendApplication.java
- notify-backend/src/main/resources/application.yaml
- notify-backend/src/test/java/com/notify/client/Auth0IdentityProviderTests.java
- notify-backend/src/test/java/com/notify/client/ClientRegistrationServiceTests.java
- notify-backend/src/test/java/com/notify/client/ClientRegistrationTests.java
- notify-backend/src/test/java/com/notify/security/Auth0RolesConverterTests.java

Actual Git change statistics: **1336 lines added, 77 lines deleted, 25 files changed**.

Statistics compare final working files with HEAD and include intended new files;
they exclude the unrelated pre-existing .github/PULL_REQUEST_TEMPLATE/ntf-7-https-security.md,
ignored outputs, credentials and test reports. IDE staging is preserved; include the latest working changes before committing. Overlapping
NTF-5 edits observed during implementation were reconciled into one validator;
the existing generated-fixture changes were retained.

## Sprint Review slide information

| Field | Evidence |
| --- | --- |
| Ticket / story / epic | NTF-5 / US-07.1 Keep secrets out of the code / NTF-55 |
| Acceptance criteria | Names-only examples and no genuine source credentials; missing secret prevents startup with named variable |
| Branch | feature/NTF-5-secrets-management |
| Proposed PR title | feat(NTF-5): Keep secrets out of the code |
| PR link | Pending creation after approval |
| Tiers affected | Backend runtime; frontend build configuration; CI, Docker exclusions and developer tooling |
| Browser E2E tests created / modified | 1 new Playwright scenario / 0 existing scenarios modified |
| Infrastructure E2E/integration | 7 Java main-process cases; 3 packaged-image failure conditions |
| Desktop / mobile results | Desktop Chromium 3/3; Pixel 7 Chromium emulation 3/3 |
| Coverage | See measured results above; no production/device coverage claim |
| Suggested complexity | 3/5: small runtime change with cross-layer security and subprocess/container verification |
| Suggested implementation quality | 4/5: both criteria exercised against real processes, scanning and browsers; human review and hosted CI remain pending |
| Known new bugs / Jira IDs | None observed; no bug IDs invented |
| AI use | Codex assisted implementation, audit, automated test execution and documentation; Noah Bouffard must review and own submission |

## Safe live demonstration

1. Show root and frontend .env.example: names and empty assignments only. Never open .env.
2. Show .gitignore/.dockerignore and run `git check-ignore .env .certs/localhost-key.pem`.
3. Run `python scripts/scan-secrets.py --self-test --history`; show redacted pass output only.
4. Show the already-running trusted HTTPS UI and /api/status (application/database UP).
5. Run `python scripts/verify-secrets-e2e.py --skip-build` with NODE_EXTRA_CA_CERTS configured.
6. Show its isolated omitted-password attempt: exit 1 and the POSTGRES_PASSWORD error; then empty/whitespace results.
7. Show desktop/mobile pass counts and Maven/frontend report summaries. Do not expand process environments, image container configuration, request credentials or provider responses.

The runner uses its own generated password and temporary project. It leaves the
normal stack available for the live UI demonstration and cleans up its own data only.

## Limitations and readiness

Local acceptance verification is complete. Real Auth0 tenant interaction and a
production deployment were outside this local run; existing automated Auth0/role
tests passed. Existing Auth0 SDK browser token caching is unchanged. No external
secrets were created, revoked or rotated, and no hosted CI run or PR link is claimed.
Scanners cannot prove universal absence of secrets; results cover local intended
source/history and the generated-marker checks described above.

The reported IDE warnings were addressed with explicit nullability contracts, null checks,
try-with-resources, signalled subprocess readiness and simpler scanner predicates. No
inspection was suppressed; the agent did not rerun IntelliJ's inspection engine. Existing build notices include Vite's
large chunk advisory, Mockito's future dynamic-agent warning, optional Maven
metadata endpoints returning 401, and CRLF-to-LF normalization. These did not cause
test/build failures. A dependency install notice about a blocked browser-tabs-lock
postinstall also did not prevent any executed frontend or browser tests. Both DevTools
launches and the production image have verified non-zero startup failure exits.

Ready for human diff review and approval to commit/push/open a PR. No such GitHub
mutation has been performed. Proposed commit:
`NTF-5: Implement secure environment variable management`.
GitHub-ready description: [NTF-5-pr.md](NTF-5-pr.md).
