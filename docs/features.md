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
