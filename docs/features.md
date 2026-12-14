[← Back to README](../README.md)

# Features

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
Deploy `auth0/actions/add-notify-roles.js` (instructions in the file): it copies
`app_metadata.roles` into the roles claim.

Auth0 setup: create a **Machine to Machine** application authorized for the
**Auth0 Management API** with the scopes `create:users` and `update:users`, then set
`AUTH0_MGMT_CLIENT_ID` and `AUTH0_MGMT_CLIENT_SECRET` in `.env`. Without them the API
answers 503, except in the `dev` profile, where logins are only simulated
(`AUTH0_MGMT_OFFLINE=true` by default) so accounts can be managed locally.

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

### Team workload (NTF-29)

Managers can open **Home > Team workload** to compare open investigations by active
employee account. The counts are stable sample values in the `mock` statistics source and zero
in the `empty` source until investigation records exist. Metrics for all employees come from one
batch source call; sorting works in either direction without refetching.
Employees opening `/workload` return to `/statistics`.

For a local-only Compose session, set `NOTIFY_DEV_USER_ROLE=MANAGER` (or `EMPLOYEE`)
and start with `docker compose -f compose.yaml -f compose.dev.yaml up`. The opt-in
override enables the `dev` profile; the default `docker compose up` does not accept
dev sign-in settings from `.env`. Never load `compose.dev.yaml` in a deployed stack.
Create employee accounts on the Accounts page to populate the workload list on a fresh database.

The Playwright E2E suite uses the isolated Compose runner to seed active employees,
an inactive employee, and a manager in PostgreSQL. It checks the manager Home link,
real employee list, summary consistency, sorting, load percentages, and the disabled
Reassign button. It also checks that an employee gets HTTP 403 and is redirected to
Statistics, and that the empty statistics source shows zeros without a Sample data badge.
The shared runner still requires the localhost TLS certificates described in the
browser testing section below, even though these workload checks use loopback HTTP.
Run both desktop Chromium and Pixel 7 with:

```powershell
cd frontend
npm run test:e2e -- team-workload.spec.ts
```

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

## Generate a search report (NTF-37 / US-03.5)

Employees and managers open **Reports** (`/reports`), choose both calendar dates,
and select **Generate report**. The generated report keeps its own date heading
when the form dates change. It lists sources searched, returned notices, and
recorded match reviews when that integration is available. Generation is read-only.
No PDF/CSV export, report storage, scheduling, or email delivery is included.

`GET /api/reports/search?startDate=2026-12-11&endDate=2026-12-14`
requires the existing Auth0 EMPLOYEE or MANAGER role. CLIENT receives 403;
unauthenticated callers receive 401. Both roles see **only their own** recorded
searches, identified by the authenticated subject, never a supplied employee ID.
The response is not cached and includes `startDate`, `endDate`, `timezone`,
`hasSearches`, `searches`, `sourcesSearched`, `noticesFound`, `reviewsAvailable`,
and `matchesReviewed`. Invalid/missing dates return 400; an excessive result set
returns 422; database failures return a sanitized 503 ProblemDetail. Empty periods
return 200 with empty lists and `hasSearches: false`.

### Data and date semantics (MVP decisions for Product Owner review)

Milestone 2 sections 4.2/4.5, use-case/domain/API diagrams, the approved report
Figma frame and role/data-access matrix are not present in this checkout. No report
design link is supplied. Existing staff Reports navigation and security role rules
are reused. The account editor stores a `GENERATE_REPORTS` permission, but no API
currently enforces account permissions; this feature follows existing role-based
authorization. Confirm report permission and manager/team scope with the Product
Owner before expanding access. These decisions are not approved Sun Life policy.

- Reporting dates use `notify.timezone` / `NOTIFY_TIMEZONE`, default
  `America/Toronto`, matching the statistics clock. Start is inclusive at local
  midnight; end is exclusive at midnight after the selected end date, including
  the full final day and handling daylight-saving transitions. ISO `yyyy-MM-dd`
  dates (years 0001-9999) are sent unchanged by the browser. Single-day ranges work.
- Only successfully executed, authenticated staff NTF-44 notice queries are
  recorded. Public/client browsing, failed/invalid searches, and opening notices
  are not employee search history. Refreshing/repeating a successful query is a
  separate execution. Raw name queries are deliberately not retained.
- NTF-44 queries the **collected obituary notice index**, not publisher websites.
  That actual queried index is the searched source, even when zero notices are
  returned. Newspaper names identify result publishers, not sites searched live.
  Automatic collector source executions must come from NTF-48 when available;
  no configured-source list or collection timestamp is treated as search history.
- `notice_search_execution` records subject, execution time, actual query source
  and NTF-44's reported total. `notice_search_result` snapshots only the returned
  notice ID, name, publisher and publication date. The migration is necessary
  because NTF-44 previously retained no execution/result history. It does not
  duplicate notice contents, client matching, or review entities. There is no
  historical backfill: searches before this migration cannot be reconstructed.
- Sources and notices are listed **per execution**, ordered by execution time/ID
  and notice ID. A notice returned by two searches appears twice. The occurrence
  count equals the notice list length. `totalFound` retains NTF-44's bounded match
  count; only its returned page (up to 50 notices) is snapshotted. This does not
  claim to list every notice in the database or every match beyond NTF-44's cap.
- Searches are selected by execution time. The review adapter must return actual
  recorded reviews for those search IDs and that subject, whose review timestamps
  also fall within the range. A later review is excluded from an earlier report;
  extending the range to include both search and review includes it. Distinct
  review references are listed once, ordered by review time/reference. Never
  infer reviews from potential matches or page views. A reviewed match does not
  establish a confirmed death.
- There is no maximum date span. A technical safeguard rejects reports above 500
  executions rather than silently truncating them. The ID query is bounded first,
  then one batch fetch loads result snapshots, avoiding collection pagination and
  N+1 queries. A repeatable-read, read-only transaction keeps generation consistent.
- No searches displays **No obituary searches were run during the selected date
  range.** A recorded zero-result search still lists its searched source, with
  `hasSearches: true`. An unavailable review integration is explicitly marked
  incomplete, separately from an available integration returning zero reviews.
- Only public notice identification fields and synthetic client references are
  permitted. Full notice contents, addresses, query terms, employee identities,
  registered client accounts and real Sun Life client data are not returned.

### Dependency status and verification

NTF-44 is integrated and now records staff executions through its existing API.
NTF-45 exists on an unmerged branch and uses a closed synthetic catalog; it is not
merged or duplicated here. NTF-46/47 review/evidence and NTF-48 collection contracts
are absent. The account `activity_log` records account changes only and is not
misused as search/review history. Implement `SearchReportReviewSource` against the
agreed NTF-46 relationships and timestamps once available. The default adapter
returns `reviewsAvailable: false`, never fabricated reviews. Scenario 1 is **blocked
for full upstream acceptance** until real reviewed-match integration exists.

The application has no localization framework or functional EN/FR switch; this
page follows the existing English convention. French translation remains dependent
on the team's shared localization work. No second localization system is added.

Backend: `.\mvnw.cmd -B -ntp verify` from `notify-backend` (Docker required).
`SearchReportTests` verifies actual PostgreSQL migration, tracking, date filtering,
privacy, access and empty periods. `SearchReportReviewFixtureTests` uses a clearly
test-only persisted synthetic review table/adapter to verify the complete DTO
contract, including unreviewed/out-of-period/unrelated exclusions. It is **fixture
verification, not completed NTF-46 integration**. Unit tests check validation,
daylight-saving boundaries, resource limits and review deduplication.

Frontend, from `frontend`: `npm ci`, `npm run lint`, `npm test`,
`npm run test:coverage`, `npm run build`. Report component tests cover all lists,
empty/zero-result/unavailable distinctions, validation, authentication headers,
loading, errors and stale requests.

Browser checks: set `NODE_EXTRA_CA_CERTS` to the mkcert root certificate as described
in [Testing](testing.md), then run `npm run test:e2e -- search-report.spec.ts`.
The existing isolated Compose runner builds/starts healthy services automatically,
uses tmpfs PostgreSQL and synthetic dev authentication, and cleans up without
touching shared database volumes. Both existing desktop Chromium and Pixel 7
emulation profiles run persisted-source/notice, empty, invalid-range, client-access
and real staff-search tracking tests. No report API responses are intercepted.
Review rendering with populated data is component/contract tested; browser checks
honestly verify unavailable reviews, so they do not establish complete Scenario 1.
Optional `E2E_EVIDENCE_DIR` saves actual screenshots outside the repository.

Normal startup remains `docker compose up --build -d --wait`. For synthetic local
staff development, use `docker compose -f compose.yaml -f compose.dev.yaml up --build
-d --wait` with `NOTIFY_DEV_USER_ROLE=EMPLOYEE` set in the local environment. Never
enable the development override on a deployed stack. Generate a staff search at
`/search` first, then report on its business date at `/reports`.
