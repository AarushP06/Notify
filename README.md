# NOTIFY

NOTIFY (Notification of Obituary & Transfer of Information) is an External Client
Project for Sun Life Financial, developed by five Computer Science students at
Champlain College Saint-Lambert, August 2026 to May 2027 (420-N53-LA).

The planned application supports obituary matching, investigation and transfer of
confirmed information. **NTF-6 / US-01.1 establishes only the shared project and
database foundation.** Authentication, business workflows and CI/CD are future
tickets. Use synthetic development data only; never load real client information.

## Architecture

```text
Browser :8080 -> Spring Boot :8080 -> PostgreSQL :5432
                React static files   separate container + named volume
                /api/status
```

- React 19 + TypeScript + Vite, npm lockfile and ESLint.
- Existing Spring Boot 4.2.0 project, Java 21 (Temurin) and Maven Wrapper 3.10.2.
- Spring Web MVC, Bean Validation, Spring Data JPA and PostgreSQL JDBC.
- Flyway migrations; Hibernate validates the schema (`ddl-auto: validate`).
- Docker multi-stage build compiles React into the executable Spring Boot JAR.
- Compose starts two services: `app` (web UI + API) and `db` (PostgreSQL 17).
- Both services share a private Compose network. Default database ports are not
  published. Only the application's host loopback port is published.
- Auth0 and GitHub Actions are planned separately.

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
git switch feature/NTF-6-project-setup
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

Edit `.env`: set `POSTGRES_PASSWORD` to a unique local development password.
The example deliberately leaves it blank; Compose rejects missing or empty
credentials. A password consisting of random letters and numbers avoids shell
and dotenv quoting differences. Keep `.env` local; Git and Docker build context
exclude it.

| Variable | Use |
| --- | --- |
| `POSTGRES_DB` | Database name; keep `notify` |
| `POSTGRES_USER` | Local database owner, example `notify_dev` |
| `POSTGRES_PASSWORD` | Required, local-only password |
| `APP_PORT` | Host application port, default `8080` |
| `POSTGRES_PORT` | Host database port for the optional development override, default `5432` |

Run from the repository root. Treat each command block below as independent: return to the repository root before starting another block that changes directories.

```sh
docker compose up --build -d
docker compose ps
docker compose logs -f app
```

Open **http://localhost:8080** after startup. Exit log following with Ctrl+C;
containers keep running. On the first build downloads can take several minutes.
For a command that waits for readiness, use
`docker compose up --build -d --wait --wait-timeout 180`.

Verify the database-backed API.

Windows PowerShell:

```powershell
Invoke-RestMethod http://localhost:8080/api/status
```

Linux/macOS:

```sh
curl --fail http://localhost:8080/api/status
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

This Windows example uses the `.env.example` username and database name. Replace
`notify_dev` and `notify` if you changed `POSTGRES_USER` or `POSTGRES_DB` in `.env`.
It avoids passing nested SQL quotes through a container shell.

Linux/macOS (uses the container's configured username and database):

```sh
docker compose exec -T db sh -c 'psql --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" --set=ON_ERROR_STOP=1 --command="SELECT version, description, success FROM flyway_schema_history;"'
```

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

1. Stop the containerized application to free port 8080:
   `docker compose stop app`.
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
The containerized application can also serve as the development API if running.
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
3. **Smoke test** - builds the image, starts the stack with Compose and checks
   `/api/status`.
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
- **Port 8080 busy:** stop the other process/container or set `APP_PORT=8081` in
  `.env`, then run `docker compose up -d` and visit http://localhost:8081.
  The container port stays 8080. Update Vite's proxy target if using another host
  API port.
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
