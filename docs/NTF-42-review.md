# NTF-42 implementation and Sprint Review evidence

Verified locally December 8, 2026, for NOTIFY / Sun Life Financial / Champlain College Saint-Lambert. Developer: Noah Bouffard.

## Implementation

US-06.6: As a client, I want to submit a support ticket so that I can get help with a problem.
Branch: `feature/NTF-42-submit-support-ticket`. Epic: NTF-54. Sprint 1 MVP.

The client page at `/support/new` reuses PublicShell, existing styling and router.
Subject (200 characters) and description (5,000) are required. Validation handles blank
input, associates errors with fields, focuses the first error and retains entered data.
Pending submissions disable controls and use a ref guard against duplicate submissions.
The page uses the existing Auth0 access-token getter and a relative same-origin fetch.
Only HTTP 201 with an actual valid ticket number produces the live confirmation; errors
preserve the form. A successful submission clears the form for another ticket.

`POST /api/support-tickets` accepts only subject/description DTO fields. The already
merged Spring Security matrix restricts creation to CLIENT. Anonymous requests receive
401, staff receive 403, and a CLIENT without a matching local account receives 403.
The service resolves `client_account.auth_subject` from `Authentication.getName()`.
Auth0 uses the token subject as this name; existing local dev authentication uses its
configured principal name. Extra body fields cannot override account ownership or numbering.
No authentication, CSRF, HTTPS, session cookie or role configuration was changed.

The transactional service validates, resolves ownership and flushes the insert before
returning a response DTO. Transaction completion precedes the controller's success response.
Existing ProblemDetail/fieldErrors conventions handle invalid input. Database exceptions
return sanitized HTTP 503 responses and never a false ticket confirmation.

Flyway `V20261208120000__ntf_42_create_support_ticket.sql` creates a minimal table:
identity key, generated unique `ticket_number`, client foreign key, subject, description
and TIMESTAMPTZ creation time. Null and whitespace-only values are constrained. Historical
migrations and Hibernate validation remain unchanged. PostgreSQL generates `SUP-` plus
the identity padded to at least six digits (without truncation for larger identifiers).
Identity allocation is concurrency safe, stable on reread, and may have gaps after rollbacks.
The client cannot supply the number. No lifecycle/status is invented without an agreed model.

## Inspection and dependencies

- Correct branch confirmed before edits. Initial tracked working tree was clean; two existing untracked NTF-5 documents were preserved.
- Feature-based Java packages, current React routing/navigation, authentication, errors, forms, migrations, tests, Compose, TLS and CI were inspected.
- No AGENTS.md or additional contribution instructions were found in the repository or checked parent directories.
- NTF-6 foundation, NTF-7 HTTPS/cookies, NTF-4 registration/Auth0, role restrictions, CI and NTF-24 are present. NTF-5 implementation is absent from this checkout; only untracked notes exist. This ticket does not claim to deliver secrets management.
- README states Milestone 2 diagrams and Figma designs will be added later. No support-specific design, database model, limits, use case or localization specification is present.
- Reused the existing reserved API endpoint and client role. The minimal schema, 200/5,000 limits, `/support/new` route and `SUP-…` numbering are implementation decisions for review.
- Existing application text is English with a static EN/FR display. No second localization framework was introduced; French localization remains a dependency.
- Auth0 tenant configuration and a registered synthetic account are required for a manual real-login demo. Automated E2E uses the already supported dev profile in a separate database/project. No real tenant login or external Auth0 settings were changed.

## Exact startup and verification commands

From `C:\Users\noahb\Desktop\Notify`, with the existing local `.env`, Docker Desktop and trusted TLS certificates:

```powershell
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 180
docker compose ps
```

Normal page: `https://localhost:8443/support/new`. HTTP 8080 redirects to HTTPS.
Existing registered clients sign in through Auth0 and open the client navigation link.
Deep-link refresh returns HTTP 200 from Spring Boot; unauthenticated POST returns 401.

Backend (repository root):

```powershell
cd notify-backend
.\mvnw.cmd -B -ntp verify
```

Frontend (start from repository root):

```powershell
cd frontend
npm ci
npm run lint
npm test
npm run test:coverage
npm run build
```

Isolated support E2E (start from repository root, use the existing credentials/certificate):

```powershell
$env:APP_PORT = '18080'
$env:HTTPS_PORT = '18443'
docker compose -p ntf42-e2e -f compose.yaml -f compose.support-test.yaml config --quiet
docker compose -p ntf42-e2e -f compose.yaml -f compose.support-test.yaml up --build -d --wait --wait-timeout 180
cd frontend
$env:NODE_EXTRA_CA_CERTS = Join-Path $env:LOCALAPPDATA 'mkcert\rootCA.pem'
npm run test:e2e
```

The final unfiltered run tested both the normal 8443 stack and isolated 18443 stack.
Use `npm run test:e2e -- support-ticket.spec.ts` for only support scenarios. CA path above
is the installed Windows path on the verification machine; elsewhere use the rootCA.pem
under `mkcert -CAROOT`. TLS verification stays enabled. The isolated override is for local
tests/CI only; it enables the existing dev principal `auth0|ntf42-e2e`, role CLIENT, and
database `ntf42_e2e`. The Playwright fixture verifies that database before seeding an
account. It only inserts synthetic accounts/tickets; no shared records or volumes are deleted.
The normal project and its data remain separate. Clear APP_PORT/HTTPS_PORT before a
subsequent normal startup. Stop isolated containers with the same Compose arguments and
`stop`; normal startup is always the unmodified base Compose configuration.

## Actual verification results

| Check | Passed | Failed/errors | Skipped |
| --- | ---: | ---: | ---: |
| Maven verify, full suite | 71 | 0 | 0 |
| Support backend integration cases (included above) | 18 | 0 | 0 |
| Vitest full suite, normal and coverage runs | 61 each | 0 | 0 |
| New support component/routing cases (included above) | 24 | 0 | 0 |
| Combined Playwright final run | 8 | 0 | 0 |
| Desktop Chromium support scenarios | 2 | 0 | 0 |
| Pixel 7 Chromium support scenarios | 2 | 0 | 0 |
| Existing HTTPS regression scenarios | 4 | 0 | 0 |

npm ci, lint, TypeScript/production build, both Compose validations/builds/startups and
all four Flyway migrations passed. Both stacks reported db/app/proxy healthy. The final
combined browser run took 8.7 seconds. Browser tests use Chromium emulation, not physical
phones. Local checks passed; hosted GitHub Actions is configured but has not run for this diff.

Backend tests exercise the real PostgreSQL 17 container, Flyway, JPA, security chain
and Auth0 role converter. MockMvc supplies HTTP requests; only the external JWT decoder
is mocked. Coverage includes valid persistence, missing/empty/whitespace input, missing
description, size boundaries, 401/403, missing local account, body ownership spoofing,
malformed JSON, foreign-key/nonblank constraints, concurrent inserts and an actual
database trigger failure returning sanitized 503. Tests never disable Spring Security.
Frontend component tests mock fetch; they are not presented as end-to-end tests.

The first frontend run found a backend-validation focus defect while fields were disabled;
this was fixed by focusing after React renders the enabled fields. Final tests pass.
Initial HTTPS API checks failed until Node was configured to trust the existing local CA;
the final browser run passes with certificate verification enabled. Windows curl's separate
Schannel revocation check failed locally; the same production route/anonymous POST checks
then passed with Node HTTPS using that trusted CA (200/401).

## PostgreSQL and acceptance evidence

The first isolated browser run persisted `SUP-000001` and `SUP-000002` for synthetic
subjects beginning `NTF42-`, owned by `auth0|ntf42-e2e`, at
`2026-12-08 21:10:10.762654+00` and `2026-12-08 21:10:10.762828+00`.
The tests compare the exact submitted subject/description, displayed number, API number,
database number, owner and timestamp. Later reruns append fresh UUID-scoped synthetic data.
No status assertion applies because this minimal model has no lifecycle/status field.
SQL found zero rows for `description LIKE 'NTF42-invalid-%'`. The concurrent backend case
persisted 12 distinct numbers and matched the returned numbers to rows. Flyway history
contained successful versions 1, 20261204003944, 20261207021218 and 20261208120000.

| Jira scenario | Evidence | Desktop | Mobile | Result |
| --- | --- | --- | --- | --- |
| Signed-in client submits subject and description; ticket is created and confirmation shows number | Existing dev CLIENT security context + local account; real HTTP 201; PostgreSQL field/owner/time assertions; response/display/row number match; visible live confirmation | PASS | PASS | PASS |
| Signed-in client submits without subject; no ticket and missing field shown | Visible/focused subject error; aria-invalid; description retained; zero browser creation requests; no success/number; independent real HTTP 400 with fieldErrors.subject and zero scoped database rows | PASS | PASS | PASS |

## Measured coverage and warnings

| Area | Lines | Other metrics |
| --- | --- | --- |
| Backend overall, JaCoCo | 96.37% (319/331) | 70.83% branches (34/48), 95.67% instructions (1482/1549) |
| Support Java package | 97.44% (38/39) | Controller/service/exception handler 100% lines; no executable branch counter reported for package |
| Frontend overall, V8 | 92.07% (244/265) | Statements 87.26%, branches 82.26%, functions 81.01% |
| SupportTicketPage | 100% (50/50) | Statements 98.43%, branches 98.11%, functions 88.88% |

Reports: `notify-backend/target/site/jacoco/index.html`, `frontend/coverage/index.html`,
`frontend/playwright-report/index.html`; generated reports/screenshots stay ignored.
The uncovered support Java line is the internal ID getter. Frontend support coverage
does not execute every response-body parsing fallback. Existing Auth0App/main bootstrap
paths are not covered by component tests; browser coverage is separate from V8 metrics.
Coverage exclusions and thresholds were not weakened.

Vite retains the >500 kB chunk advisory; code splitting is outside this ticket. npm ci
reported zero vulnerabilities and blocked the existing browser-tabs-lock postinstall script;
all checks succeeded without approving it. Testcontainers/Hibernate informational messages
and test-only warnings do not indicate failed assertions. IntelliJ's inspection engine
was not available, so no claim is made that every IDE inspection was executed. JPA/DTO
members may appear unused to static analysis while framework reflection uses them; any
remaining genuine IDE defect should still be reviewed, not suppressed.

IntelliJ diagnostics follow-up: the reported Jackson `asText()` deprecation was fixed
using `asString()`. The persistence test now checks hydrated subject/description values
through the entity getters. The missing data-source/table/column diagnostics need a
local IntelliJ PostgreSQL or DDL data source based on the Flyway migrations, associated
with the JPA mappings. `ticketNumber` is intentionally not assigned by Java: PostgreSQL
computes it and Hibernate reads it using `@Generated`. The function/trigger named
`ntf42_refuse_insert` exists only during the failure-path test in Testcontainers and is
dropped in its finally block; it is intentionally absent from the application schema.
IntelliJ cannot resolve that transient object against the normal database. No inspection
was disabled and no test-only objects were added to production migrations.

## Final review and changed files

Reviewed role checks, security-context ownership, DTO boundaries, validation, parameterized
JPA access, React escaped rendering, constraints, generated numbers, transaction failure,
route refresh, accessibility, responsive layout and existing tests. Desktop validation and
mobile confirmation screenshots were visually inspected; no page-width overflow occurred.
No credentials, real client data, private keys, generated artifacts or teammate changes
are part of NTF-42. No historical migrations or security policies were altered.

NTF-42 statistics: **1231 lines added, 2 lines deleted, 23 files changed**.
Counts include the new untracked NTF-42 files and documentation; they exclude the two
pre-existing untracked NTF-5 documents. Codex has not staged, committed, pushed or published changes; existing user staging is preserved.

Changed-file manifest:

- `.dockerignore` (modified)
- `.github/workflows/ci-cd.yml` (modified)
- `.gitignore` (modified)
- `README.md` (modified)
- `compose.support-test.yaml` (created)
- `docs/NTF-42-pr.md` (created)
- `docs/NTF-42-review.md` (created)
- `frontend/e2e/support-ticket.spec.ts` (created)
- `frontend/src/App.tsx` (modified)
- `frontend/src/PublicShell.tsx` (modified)
- `frontend/src/SupportTicketPage.css` (created)
- `frontend/src/SupportTicketPage.test.tsx` (created)
- `frontend/src/SupportTicketPage.tsx` (created)
- `frontend/src/SupportTicketRouting.test.tsx` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicket.java` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicketController.java` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicketExceptionHandler.java` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicketRepository.java` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicketRequest.java` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicketResponse.java` (created)
- `notify-backend/src/main/java/com/notify/support/SupportTicketService.java` (created)
- `notify-backend/src/main/resources/db/migration/V20261208120000__ntf_42_create_support_ticket.sql` (created)
- `notify-backend/src/test/java/com/notify/support/SupportTicketTests.java` (created)

## Sprint Review slide information

| Item | Evidence |
| --- | --- |
| Jira / story | NTF-42 / US-06.6 Submit a support ticket |
| Branch | feature/NTF-42-submit-support-ticket |
| Proposed PR title | feat(NTF-42): Implement client support ticket submission |
| PR link | Pending approval and PR creation; no PR exists |
| Lines/files | Same actual NTF-42 statistics above |
| Tiers touched | 3 application tiers: React UI, Spring API/service, PostgreSQL persistence; plus tests/CI/docs |
| E2E tests created / modified | 2 scenario definitions created / 0 existing definitions modified; 4 new browser executions |
| Desktop / mobile | 2/2 support scenarios each; all 8 combined checks pass |
| Coverage | Measured JaCoCo/V8 results above |
| Suggested complexity | 3/5: crosses three tiers, identity mapping, migration, validation and concurrent numbering; no ticket-management workflow |
| Suggested implementation quality | 4/5: both criteria tested against real PostgreSQL and desktop/mobile browsers, secure ownership and error handling; live Auth0 login/French/design confirmation remain dependencies |
| Known introduced bugs / Jira IDs | None identified in executed checks; no bug IDs created |

Capture manually: a before client home/help screen without submission (from the base build
in a separate checkout), the new empty form/navigation, a synthetic successful confirmation
with its number, the missing-subject error retaining description, the mobile success/error
states, scoped PostgreSQL evidence and the desktop/mobile Playwright report. Do not reset
this working tree for a before screenshot. Do not show tokens, credentials or real client data.

AI disclosure: OpenAI Codex was used extensively for inspection, code/test implementation,
execution/debugging, screenshot/coverage review and documentation. Tools were PowerShell,
Maven, npm/Vitest, Docker Compose/PostgreSQL, Playwright, JaCoCo and local image viewing.
No subagents, external messages, Jira edits or publishing tools were used. Noah must review
the work before submission; no human-review completion is asserted.

## Live demonstration (about 90 seconds)

1. 0:00-0:15: Sign in through Auth0 as an authorized synthetic registered client. Say: "NTF-42 lets a client ask for help."
2. 0:15-0:30: Choose **Submit a support ticket**. Enter subject `Synthetic account access problem` and description `This is a synthetic Sprint Review request for help signing in.`
3. 0:30-0:45: Submit; show **Ticket submitted successfully** and read the actual `SUP-…` number. Explain it comes from PostgreSQL, not the browser.
4. 0:45-1:00: Show a safely scoped synthetic PostgreSQL row with matching number, subject and owner; point out the timestamp.
5. 1:00-1:15: Leave subject empty, enter another synthetic description and submit. Show **Subject is required.** Explain the browser sends no creation request and the API also rejects invalid input without an insert.
6. 1:15-1:30: Show Playwright's two support scenarios passing on desktop and Pixel 7 emulation. State that these use the real API/database with existing isolated local dev authentication, while this manual sign-in uses Auth0.

## Git preparation and readiness

Proposed commit: `NTF-42: Implement client support ticket submission`.
Proposed PR title: `feat(NTF-42): Implement client support ticket submission`.
GitHub-ready body: [NTF-42-pr.md](NTF-42-pr.md).

Ready for human review and approval to commit/create a PR. Both mandatory scenarios pass.
Confirm inferred design choices with the team when Milestone 2 becomes available. Live
Auth0 tenant login, hosted CI and French localization are not claimed as verified/delivered.
No commit, push, merge, PR creation or Jira update has been performed.
