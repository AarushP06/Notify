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

## Prepare a death transfer (NTF-38 / US-04.1)

Once a case is closed as death confirmed (NTF-40), the employee clicks **Prepare transfer** on
the case page (`/investigations/{id}`). The package goes to the managers, who see it on
**Transfers** (`/transfers`). Approving or rejecting it is NTF-33 (below).

- `POST /api/investigations/{id}/transfer` prepares the package (HTTP 201) for employees and
  managers. It copies the client details, the obituary notice, the closing note and the case's
  evidence into `transfer_package` and `transfer_package_evidence`, so later changes to those
  records don't change what the manager reviews. Its status is `PENDING_APPROVAL`.
- A case that is not closed as death confirmed gets HTTP 409 `DEATH_NOT_CONFIRMED` and no
  package. A case gets one package at a time; a second request gets HTTP 409 `ALREADY_PREPARED`
  (after an NTF-33 rejection, a new one can be prepared once the case is closed again).
- `GET /api/transfers` lists the packages, newest first, and `GET /api/transfers/{id}` returns
  one. Managers only.
- `GET /api/investigations/{id}` returns `transfer` (ID, status, date) once a package exists.

To try it locally, close dev case 1043 (`/investigations/00000000-0000-0000-0000-000000004612`,
the only sample case with evidence) as death confirmed, then click **Prepare transfer**.

## Approve a death transfer (NTF-33 / US-04.2)

On **Transfers**, a manager clicks **Approve** on a package waiting for review, or **Reject** and
gives a reason. Employees can't do either: the page and `/api/transfers/**` are managers only (HTTP 403).

- `POST /api/transfers/{id}/approve` marks it `APPROVED`. `POST /api/transfers/{id}/reject` with
  `{"reason": "..."}` marks it `REJECTED`; a blank reason (or longer than 1,000 characters) gets
  HTTP 400 and changes nothing. Both save who decided and when (`decided_by`, `decided_at`,
  `decision_reason`) and return the package with its `decision`. A package that was already
  decided gets HTTP 409 `ALREADY_DECIDED`. Two managers deciding at once run one after the other
  (row lock).
- **Another manager must review it.** Managers can prepare packages too, but the manager who
  prepared one can't approve it: HTTP 409 `OWN_TRANSFER`, "Another manager must review this
  transfer.", and nothing changes.
- **Rejecting reopens the investigation** (`review_record` back to `IN_REVIEW`) and removes the
  date of death NTF-40 recorded on the client. The reason is shown on the case page and in the
  case history ("Transfer rejected: investigation reopened"). The rejected package keeps the
  closing note it was sent with. Once the case is closed again, a new package can be prepared:
  "one package per case" now only counts packages that were not rejected.
- **The employee who prepared it is notified** in Notify: a message on their home page
  (`staff_notification`), with a link to the case. `GET /api/notifications` returns the signed-in
  person's own 50 newest, and `POST /api/notifications/{id}/read` marks one read; nobody can read
  or mark someone else's (HTTP 404). No email is sent.
- Sending an approved transfer to the NTF-24 destination is NTF-20; logging every transfer is NTF-34.

`frontend/e2e/transfer-decision.spec.ts` runs the three scenarios on the real stack:

```powershell
cd frontend
npm run test:e2e -- transfer-decision.spec.ts
```

### Team workload (NTF-29)

Managers can open **Home > Team workload** to compare open investigations by active
employee account. The counts are stable sample values in the `mock` statistics source and zero
in the `empty` source until investigation records exist. Metrics for all employees come from one
batch source call; sorting works in either direction without refetching.
Employees opening `/workload` return to `/statistics`.


### Review a possible match (NTF-46, backend part 1)

`client_record` stores Sun Life policy clients, separately from web `client_account`.
`candidate_match` links one client record to one obituary notice, with a score and a
reusable PENDING / CONFIRMED / DISMISSED status. The same migration adds structured
notice birth date and spouse fields; NTF-48 may fill them during collection later.
There is no matching or scoring process in this part.

Employees and managers can GET `/api/matches/{id}` for the client and notice blocks,
score strength and five compared fields. `POST /api/matches/{id}/decision` accepts
`SAME_PERSON`, `DIFFERENT_PERSON` or `NOT_SURE`, plus an optional reason of at most
500 characters. The first two choices confirm or dismiss the match; `NOT_SURE`
leaves it pending. A final match cannot be decided again (409). Each choice is
written to the append-only `match_decision` table in the same transaction. That table
belongs to the match because `activity_log` belongs to a user account, while the
deciding identity might not have a local account row. This endpoint does not close a case.

The dev profile alone seeds three fictional examples into empty tables: case 1042
(`00000000-0000-0000-0000-000000004611`) has a spouse surname to review, case 1043
(`...4612`) has agreeing fields, and case 1044 (`...4613`) is a weak 41% match.
The seed uses the existing fictional dev notices and never runs in the regular profile.

The API E2E suite starts an isolated Compose stack with a tmpfs PostgreSQL database,
checks the three samples and role access, then submits decisions and checks the stored
status and history. It runs on desktop Chromium and Pixel 7 with the existing runner:

```powershell
cd frontend
npm run test:e2e -- match-api.spec.ts
```

NTF-46 part 2 adds the employee and manager page at `/investigations/matches/{id}`.
It compares the five structured fields, highlights weak scores, and saves a decision
through the match API. Confirmed and dismissed matches show a saved state and cannot
be decided again. The browser E2E suite opens all three dev samples, dismisses a weak
match, checks the stale-decision conflict, confirms a match as a manager, saves a
pending review with a reason, and checks missing-match and client access:

```powershell
cd frontend
npm run test:e2e -- assess-match.spec.ts
```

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

### Browser (E2E) tests for NTF-57 sign-in

`sign-in.spec.ts` signs in for real, without the Auth0 tenant:

```powershell
cd frontend
npm run test:e2e -- sign-in.spec.ts
```

- The runner starts `app-signin` (Notify built with sign-in configured, no dev user) and
  `fake-auth0` (`e2e/fake-auth0.ts`), a stand-in for Auth0's token endpoint that signs real JWTs.
  The backend reaches it through `AUTH0_SIGNIN_BASE_URL` and checks tokens with its JWK set, so
  the JWT signature, issuer, audience and roles claim are all checked. The fake accepts any
  `@e2e.test` address (`manager…` gets MANAGER) with one password generated for each run.
- The tests sign in on Notify's own page and check that the browser never loads another host,
  stay signed in after a reload, sign out, show "The email or password is incorrect.", stop
  repeated wrong passwords with HTTP 429, and save a transfer destination with the signed-in
  manager's token (the NTF-24 token fix).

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
recorded match decisions made by the signed-in employee. Generation is read-only.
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
- Searches are selected by execution time. Reviewed matches come from NTF-46's
  append-only `match_decision`, filtered by `decided_by` (authenticated subject)
  and `decided_at` in the selected range. Each decision includes its audit ID,
  candidate-match UUID, opaque client-record UUID, timestamp and decision outcome
  (`SAME_PERSON`, `DIFFERENT_PERSON`, `NOT_SURE`). Repeated decisions remain distinct;
  database joins do not multiply them. Candidate status and NTF-40 `review_record`
  investigation closures do not substitute for decisions. No search-execution FK
  exists on decisions, so reviews are reported even without searches in the period.
  Review rows have no invented `searchId`. The existing `syntheticClientReference`
  JSON field contains the client-record UUID for API compatibility; names, policy
  numbers and decision reasons are not exposed. A reviewed match does not establish
  a confirmed death. Rows are ordered by review time and reference.
- There is no maximum date span. A technical safeguard rejects reports above 500
  executions rather than silently truncating them. The ID query is bounded first,
  then one batch fetch loads result snapshots, avoiding collection pagination and
  N+1 queries. A repeatable-read, read-only transaction keeps generation consistent.
- No searches displays **No obituary searches were run during the selected date
  range.** A recorded zero-result search still lists its searched source, with
  `hasSearches: true`. `reviewsAvailable` is true for the integrated decision source;
  an empty decision list displays **No matches reviewed.** Database errors return 503.
- Only public notice identification fields and opaque client-record identifiers
  are returned. Full notice contents, addresses, query terms, employee identities,
  registered client accounts and real Sun Life client data are not returned.

### Dependency status and verification

NTF-44 records staff executions through its existing API. NTF-45/46/47/48 and
NTF-40/38 are integrated from main. `JpaSearchReportReviewSource` uses the existing
`MatchDecision` and `CandidateMatch` entities. It queries only to-one associations
and scopes decisions to the authenticated employee, including for managers.
Actual publisher/obituary-source reporting, using collection provenance with agreed
reporting semantics, is a possible future improvement. The current source label
remains **Collected obituary notice index**.

The application has no localization framework or functional EN/FR switch; this
page follows the existing English convention. French translation remains dependent
on the team's shared localization work. No second localization system is added.

Backend: `.\mvnw.cmd -B -ntp verify` from `notify-backend` (Docker required).
`SearchReportTests` verifies PostgreSQL tracking, date filtering, privacy, access
and empty periods. `SearchReportReviewFixtureTests` uses the tracked
`report/ntf37-review-fixture.sql` resource to insert synthetic rows into the real
migrated tables and exercises the production review source. Tests cover date
boundaries, other employees, repeated decisions, empty results and all three
report sections. `SearchReportMigrationTests` initializes the current main schema
through V20261216120000, applies only V20261216140000, validates and verifies
existing data survives. Unit tests check validation, DST, limits and deduplication.

Frontend, from `frontend`: `npm ci`, `npm run lint`, `npm test`,
`npm run test:coverage`, `npm run build`. Report component tests cover all lists,
empty/zero-result distinctions, decisions without searches, validation,
authentication headers, loading, errors and stale requests.

Browser checks: set `NODE_EXTRA_CA_CERTS` to the mkcert root certificate as described
in [Testing](testing.md), then run `npm run test:e2e -- search-report.spec.ts`.
The existing isolated Compose runner builds/starts healthy services automatically,
uses tmpfs PostgreSQL and synthetic dev authentication, and cleans up without
touching shared database volumes. Both existing desktop Chromium and Pixel 7
emulation profiles run persisted-source/notice, empty, invalid-range, client-access
and real staff-search tracking tests. No report API responses are intercepted.
Browser checks insert real match decisions and verify populated review rendering,
calendar boundaries, employee isolation and repeated decisions without duplicates.
Optional `E2E_EVIDENCE_DIR` saves actual screenshots outside the repository.

Normal startup remains `docker compose up --build -d --wait`. For synthetic local
staff development, use `docker compose -f compose.yaml -f compose.dev.yaml up --build
-d --wait` with `NOTIFY_DEV_USER_ROLE=EMPLOYEE` set in the local environment. Never
enable the development override on a deployed stack. Generate a staff search at
`/search` first, then report on its business date at `/reports`.
## Search sample client records (NTF-45 / US-02.4)

Employees and managers open **Search records** at `/search` (default staff mode,
also `/search?mode=clients`). Public visitors and clients retain NTF-44's public
notice search. Staff can select **Search public obituary notices** at
`/search?mode=notices`; existing notice cards and full-notice navigation remain.

`GET /api/client-matches?name=Jean%20Tremblay` requires EMPLOYEE or MANAGER under
the existing Spring Security staff access matrix. It uses the usual Auth0 bearer
token; anonymous callers get 401 and CLIENT/unknown roles get 403. Responses have
`Cache-Control: no-store`. No account details or JPA entities are returned.

The single required criterion is an obituary name with at least two letters and
at most 100 characters after trimming, matching NTF-44 validation. Spaces,
hyphens, apostrophes and accents are supported. Missing, blank, too short and
overlong names return HTTP 400 ProblemDetail with `detail` and `fieldErrors.name`
before accessing either source. Duplicate names or unknown query parameters,
including source selectors, also return 400. No date/location filter, score,
pagination or sorting control is added; NTF-44 does not implement these yet.

### Synthetic client boundary

`SyntheticClientCatalog` holds eight immutable fictional profiles with predictable
`SYN-` identifiers, full name, nullable birth year and nullable city. It is a closed
catalog, independent of authentication accounts in every environment. There is no
repository, import endpoint, runtime data-source setting or request flag that can
select real records. Search depends only on this catalog and `NoticeSearchService`.
Adding an account cannot add a matching profile. No actual client dataset is used.
No contact, financial, policy, SIN or account identifiers are held in the catalog.

The small fixed catalog is an MVP implementation decision, not an approved Sun Life
specification. It avoids an editable sample table that could accidentally receive
account imports. Catalog data is available without seeding a database, survives
restarts unchanged, and cannot create duplicate rows. No Flyway migration is needed.
Matches are calculated on request, never persisted; there is no established
candidate/investigation handoff model in this checkout. Nothing changes client
status or creates investigations. Existing volumes and migrations are untouched.

### Matching rules and limitations

1. Reuse NTF-44's stored-notice name search: all search words must occur in the
   notice name. Its query considers up to 500 candidates and compares the 50 most
   recent results. The UI discloses these limits; narrow the name when needed.
2. Compare each returned notice against the closed catalog. Full normalized names
   must be equal; a partial name can find a notice but cannot establish a client pair.
   Normalization follows existing NTF-44 rules: strip accents, ignore case and
   apostrophes, replace hyphens with spaces, trim and collapse whitespace.
   No fuzzy matching, nicknames or reordered full names are inferred.
3. Compare birth year and city only when both sides provide them. City uses the
   same text normalization. Never infer a birth date or year from age/death date.
4. An unequal available year or city yields `CONFLICTING_INFORMATION`, returned
   separately in `conflicts` and excluded from potential-match totals. This
   conservative city rule can miss people who moved; employees must investigate.
5. An equal name plus at least one equal available year/city and no conflict yields
   `POTENTIAL_MATCH`. An equal name without corroboration yields `AMBIGUOUS` and
   is explicitly marked as requiring investigation. Both appear in `matches`.
6. Different names are omitted. Multiple synthetic people/notices remain separate
   pairs; a corroborated result can still be ambiguous in the real world.

No result confirms a death. There are no confidence percentages or automatic
decisions. Matching/missing/conflicting attributes remain visible for review.
Birth-year equality is less precise than date-of-birth equality; the existing
obituary model contains only `birthYear`, so date-of-birth comparisons are unavailable.

The JSON response is `{name, syntheticClients:true, total, noticesSearched,
noticeTotal, matches:[], conflicts:[]}`. Each pair contains `client` (id, fullName,
birthYear, city), the existing NTF-44 `NoticeSummary` (id, name, dates, city,
newspaper, excerpt), `noticeSource`, `status`, `matchingAttributes` and
`conflictingAttributes`. Attribute codes are NAME, BIRTH_YEAR and CITY.
A valid zero-match search returns HTTP 200 with an empty `matches` array. The UI
announces no potential matches and can still show separately excluded conflicts.
Loading, invalid criteria, unavailable service and denied access have distinct
states; a new search hides older results and aborts obsolete requests.

### NTF-48 integration boundary and deterministic fixtures

No NTF-48 collector is present in the inspected main/feature checkout. Matching
uses existing `NoticeSearchService` / `ObituaryNoticeRepository` and the existing
`obituary_notice` table. No collector, scraper or duplicate obituary table is added.
The expected stored contract is the existing `ObituaryNotice`: generated id,
fullName, nullable birthYear/city, required deathDate/newspaper/publishedOn/
noticeText/collectedAt, optional HTTPS sourceUrl, database-generated searchName.
Nathan can populate that table without changing the matching API. Confirm his
eventual schema, deduplication and source provenance with him before declaring
integration complete. The 50/500 inherited search caps remain an integration limit.

Existing `DevSampleNotices` loads ten fictional notices only with the `dev` profile
and only into an empty obituary table. It does not overwrite existing notices.
Reserved URLs starting `https://example.com/notify-dev/notices/` are labeled
`DEVELOPMENT_FIXTURE`; other records are labeled `STORED_NOTICE`, which does not
assert that NTF-48 collected or verified them. Never present fixtures as collected
notices. Without `dev`, no fictional obituary data is automatically loaded.

| Synthetic client | Relevant fictional notice | Expected outcome |
| --- | --- | --- |
| SYN-001 Jean Tremblay, 1948, Laval | Jean Tremblay, 1948, Laval | Potential; name/year/city |
| SYN-002 whitespace/capitalization variant | Same Jean notice | Potential; same normalized attributes; separate person |
| SYN-003 Jean Tremblay, 1975, Laval | Same Jean notice | Conflict: birth year; excluded |
| SYN-004 Jean Tremblay, no year/city | Same Jean notice | Ambiguous; name only |
| SYN-005 Fictional Zzyx | No notice | No match |
| SYN-006 Lucien Gagnon, 1940, Montréal | Lucien Gagnon, no year/city | Ambiguous; optional notice data absent |
| SYN-007 Céline Tremblay, 1949, Montréal | Céline Tremblay, 1949, Montréal | Potential; accented search supported |
| SYN-008 Jean Tremblay, 1948, Québec | Jean notice in Laval | Conflict: city; excluded |

Unit/integration tests create their own deterministic obituary fixtures in an
isolated PostgreSQL Testcontainer; they do not depend on dev application seeding.
Browser tests use the existing dev notices in their own ephemeral Compose database.

### Development and verification

With the configured local database running, start the backend from `notify-backend`:
`$env:SPRING_PROFILES_ACTIVE='dev'; $env:NOTIFY_DEV_USER_ROLE='EMPLOYEE';
.\mvnw.cmd spring-boot:run` (existing database environment variables are required;
see environment/development guides). From `frontend`, `npm ci` then `npm run dev`.
Open `http://localhost:5173/search`. Standard production HTTPS startup remains
`docker compose up --build -d` from the root; it uses Auth0, not a dev user.

Run `.\mvnw.cmd -B -ntp verify` in `notify-backend`; it includes matching rules,
actual Flyway/PostgreSQL searches, validation without repository calls, staff
authorization, refusal of source overrides and portal-account isolation. A
synthetic portal sentinel with a matching name is neither included nor modified;
account repository mocks must receive no calls. Existing NTF-44 tests still run.

In `frontend`, run `npm ci`, `npm run lint`, `npm test`, `npm run test:coverage`,
`npm run build`. `ClientMatchSearch.test.tsx` covers API requests, token forwarding,
results/evidence, privacy labeling, ambiguity/conflicts, invalid/empty/loading/error
states and the existing NTF-44 staff search mode. These are component tests.

For actual desktop Chromium and Pixel 7 emulation, install Chromium and configure
trusted local certificates as in the testing guide, then run:

```powershell
cd frontend
$env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
npm run test:e2e -- client-matches.spec.ts
```

The existing runner automatically builds a unique project and ephemeral tmpfs
PostgreSQL. It adds an employee app and HTTPS proxy for the four NTF-45 scenarios;
`E2E_EMPLOYEE_PORT` optionally selects its HTTPS port. The default Caddy upstream
is unchanged; this test-only proxy sets `APP_UPSTREAM=app-employee:8080`. No generated
container name is used. Existing client/manager processes and tests are preserved.
Unfiltered CI browser runs discover the new spec automatically. Screenshots are
saved outside the checkout under the OS temp directory at
`notify-ntf45-screenshots/<isolated-project>/<browser-profile>/`.

Milestone 2 documents, the access-control specification, and actual Figma mockups
are unavailable in this checkout; the existing Figma node references and search
design conventions were reused. There is no working application translation
system (EN/FR is static), so this follows the established English UI convention.
French localization remains dependent on the team's localization work. The
matching rules, catalog and response limits above are documented MVP decisions
pending team review, not claimed approved client specifications.
