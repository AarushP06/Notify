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
