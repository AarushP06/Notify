# feat(NTF-42): Implement client support ticket submission

## Jira and user story

NTF-42 / US-06.6, Epic NTF-54 (E06 Client Portal and Support), Sprint 1 MVP.
As a client, I want to submit a support ticket so that I can get help with a problem.

## Description

A registered, signed-in client can submit a subject and description at `/support/new`.
The API persists the ticket in PostgreSQL and the page confirms the actual ticket number.
A missing subject shows an accessible field error and creates no ticket.

## Frontend

- Reuse PublicShell, client navigation, React Router, Auth0 token getter, design tokens and fetch conventions.
- Required subject/description, 200/5,000 character limits, field errors, focused invalid fields and live status announcements.
- Disable submission while pending, retain input after recoverable errors and show success only for a valid HTTP 201 response.
- Protect the client route; preserve the existing staff `/support` route.

## Backend and database

- Implement the already reserved CLIENT-only `POST /api/support-tickets`; request contains only subject and description.
- Resolve the local account from the security context subject; request-supplied ownership and numbering cannot override it.
- Return HTTP 201 with `{"ticketNumber":"SUP-000001"}` and `Cache-Control: no-store`.
- Reuse ProblemDetail with `fieldErrors` for HTTP 400; preserve existing 401/403 behavior and stateless security.
- Add transactional service, DTOs, JPA entity/repository and sanitized database-failure responses.
- Add Flyway `V20261208120000__ntf_42_create_support_ticket.sql`, without changing historical migrations.
- Required fields, nonblank database checks, client foreign key, UTC timestamp and unique generated ticket number.
- PostgreSQL derives `SUP-` plus the identity padded to at least six digits. Concurrent inserts cannot duplicate it; gaps are allowed.

## Acceptance criteria

- [x] Signed-in client submits valid subject/description; ticket persists and visible confirmation contains its actual number.
- [x] Missing subject shows the field error; frontend sends no creation request; direct invalid API submission returns 400 and inserts nothing.

Both scenarios passed desktop Chromium and Pixel 7 Chromium emulation using the real backend and PostgreSQL.

## Actual local verification (December 8, 2026)

| Check | Result |
| --- | --- |
| Maven wrapper verify | 71 passed, 0 failures/errors/skips; includes 18 support PostgreSQL integration cases |
| npm ci | Passed; 0 reported vulnerabilities |
| npm run lint | Passed |
| npm test / npm run test:coverage | 61 passed, 0 failed/skipped; includes 24 support component/routing cases |
| npm run build | Passed TypeScript and production build |
| Docker Compose config, builds, startup | Normal and isolated stacks healthy; all migrations applied |
| Combined Playwright suite | 8 passed, 0 failed/skipped |
| Desktop Chromium | 4 passed: 2 support + 2 existing HTTPS tests |
| Pixel 7 Chromium emulation | 4 passed: 2 support + 2 existing HTTPS tests |
| Database evidence | Display/API/row numbers match; subject, description, owner and timestamp asserted; invalid inserts absent |
| Concurrent submission | 12 real PostgreSQL submissions produced 12 distinct persisted numbers |
| Backend coverage | 96.37% lines (319/331), 70.83% branches (34/48) |
| Support backend coverage | 97.44% lines (38/39); controller/service/handler 100% lines |
| Frontend coverage | 92.07% lines, 87.26% statements, 82.26% branches, 81.01% functions |
| Support page coverage | 100% lines, 98.43% statements, 98.11% branches, 88.88% functions |

CI configuration now starts an isolated dev-profile support stack after the existing HTTPS suite.
Hosted GitHub Actions has not run for these uncommitted changes.

## How to test

1. Use the existing local `.env` and trusted TLS certificates, then run `docker compose up --build -d --wait --wait-timeout 180` at the repository root.
2. Sign in with an authorized synthetic Auth0 client account registered in Notify.
3. Open `https://localhost:8443/support/new`, enter synthetic subject/description, and submit. Expect confirmation and a `SUP-…` number.
4. Leave subject empty on another attempt. Expect the subject error and no creation request.
5. Run `.\mvnw.cmd -B -ntp verify` from `notify-backend` and frontend install/lint/test/coverage/build commands from README.
6. Follow README's isolated Compose/Playwright commands for both desktop and mobile automated scenarios; no real Auth0 account is needed for that existing dev-profile test flow.

## Limitations and decisions

- Milestone 2, support schema and support-specific Figma references are absent; endpoint authorization already exists. Minimal schema, field limits and number convention are documented decisions.
- English follows the current application. The static EN/FR display has no localization implementation; French depends on the team's localization work.
- No ticket lifecycle/status, listing, replies, assignment, attachments, notifications or other management functionality is introduced.
- Browser E2E uses existing local dev authentication with an isolated synthetic client. Auth0 claims/security filters are exercised in backend tests, but live Auth0 tenant login is not automated here.
- Mobile results are browser emulation, not physical-device or Safari tests.
- Existing Vite bundle-size advisory remains; npm blocked an existing dependency's postinstall script, with build/tests succeeding. No security warnings were suppressed.
- Real Sun Life client data, credentials and private keys are absent from this diff. Existing untracked NTF-5 documents are unrelated and excluded.

## AI use disclosure

OpenAI Codex was used extensively to inspect the repository, implement the feature, write and execute tests, inspect screenshots and coverage, review the diff and draft documentation. Tools: PowerShell/Maven/npm, Docker Compose/PostgreSQL, Playwright, Vitest, JaCoCo and local image inspection. No subagents, external messages, Jira changes or repository publishing were used. Noah Bouffard should review and own the submitted work; no claim of completed human review is made.

## Reviewer checklist

- [ ] Confirm schema, limits, number convention and English-only scope against team requirements when available.
- [ ] Review security-context ownership and CLIENT-only endpoint policy.
- [ ] Review migration ordering with concurrent team branches.
- [ ] Check both acceptance scenarios and persisted/displayed number match.
- [ ] Review desktop/mobile results and coverage reports.
- [ ] Confirm test Compose override is used only in the isolated local/CI project.
- [ ] Run hosted CI after PR approval.
- [ ] Review AI-generated implementation and documentation.
