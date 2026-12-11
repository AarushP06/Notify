[← Back to README](../README.md)

# Running the Application with Docker

## Start from a clean clone

Required for the complete stack: **Git, Docker with Linux containers, and the Docker
Compose plugin**. Docker Desktop includes Docker Engine and Compose on Windows
and macOS. Start Docker Desktop first. Initial builds need internet access for
images and dependencies. No host Java, Maven or Node installation is required.

```sh
git clone https://github.com/AarushP06/Notify.git
cd Notify
git switch feature/NTF-7-https-security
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

Edit `.env`: set `POSTGRES_USER` to your local database role and `POSTGRES_PASSWORD` to a unique local development password.
The example deliberately leaves it blank; Compose rejects missing or empty
credentials. A password consisting of random letters and numbers avoids shell
and dotenv quoting differences. Keep `.env` local; Git and Docker build context
exclude it.

| Variable | Use |
| --- | --- |
| `POSTGRES_DB` | Database name; keep `notify` |
| `POSTGRES_USER` | Local database owner, example `notify_dev` |
| `POSTGRES_PASSWORD` | Required, local-only password |
| `APP_PORT` | Caddy HTTP redirect port, default `8080` |
| `HTTPS_PORT` | Caddy HTTPS host port, default `8443`; also used in redirect destinations |
| `PUBLIC_HOST` | Canonical hostname only, default `localhost`; no scheme, path or port |
| `APP_BIND_ADDRESS` | Bind address, default `127.0.0.1`; deployment may use `0.0.0.0` |
| `TLS_CERT_FILE` / `TLS_KEY_FILE` | Host PEM certificate/full chain and private key paths |
| `HSTS_MAX_AGE` | Seconds, default `0` locally; no preload or subdomain policy |
| `POSTGRES_PORT` | Host database port for the optional development override, default `5432` |

### Generate and trust a local certificate (NTF-7)

Install [mkcert](https://github.com/FiloSottile/mkcert) once. Each developer must
create their own CA and key; never share a CA private key or commit `.certs`.
The certificate SAN includes localhost, IPv4 loopback and IPv6 loopback.

Windows PowerShell (restart the terminal after installation to refresh PATH):

```powershell
winget install --id FiloSottile.mkcert --exact
# In the restarted terminal, at the repository root:
$env:TRUST_STORES = 'system'
mkcert -install
New-Item -ItemType Directory -Force .certs | Out-Null
mkcert -cert-file .certs/localhost.pem -key-file .certs/localhost-key.pem localhost 127.0.0.1 ::1
```

`TRUST_STORES=system` avoids modifying an administrator-owned Java keystore;
the application does not terminate TLS and does not need Java to trust this CA.
Windows may request permission to install the local CA. Restart browsers after
installing it. The CA lives outside the repository (`mkcert -CAROOT`).

macOS: `brew install mkcert` (also `brew install nss` if using Firefox).
On Debian/Ubuntu: `sudo apt-get install mkcert libnss3-tools`; other Linux systems
should follow mkcert's installation instructions. Then, from the repository root:

On a fresh Linux/headless machine, initialize Chromium's NSS store before
`mkcert -install` (leave an existing store intact):

```sh
mkdir -p "$HOME/.pki/nssdb"
test -f "$HOME/.pki/nssdb/cert9.db" || certutil -N --empty-password -d "sql:$HOME/.pki/nssdb"
export TRUST_STORES=system,nss
```

On either Linux or macOS:

```sh
mkcert -install
mkdir -p .certs
mkcert -cert-file .certs/localhost.pem -key-file .certs/localhost-key.pem localhost 127.0.0.1 ::1
chmod 600 .certs/localhost-key.pem
```

Private keys are read-only bind mounts into Caddy, never copied into the app
image. Missing certificate files fail startup rather than becoming directories.

Run from the repository root. Treat each command block below as independent: return to the repository root before starting another block that changes directories.

```sh
docker compose up --build -d
docker compose ps
docker compose logs -f app proxy
```

Open **http://localhost:8080**; it redirects to **https://localhost:8443**.
If upgrading an already running pre-HTTPS stack, first run `docker compose down`
(without `--volumes`) once to recreate the changed network and retain the database.
Exit log following with Ctrl+C;
containers keep running. On the first build downloads can take several minutes.
For a command that waits for readiness, use
`docker compose up --build -d --wait --wait-timeout 180`.

Verify the database-backed API.

Windows PowerShell:

```powershell
$caFile = Join-Path (mkcert -CAROOT) 'rootCA.pem'
Invoke-RestMethod https://localhost:8443/api/status
```

Linux/macOS:

```sh
curl --fail --cacert "$(mkcert -CAROOT)/rootCA.pem" https://localhost:8443/api/status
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

This Windows example uses a chosen local username and the default database name. Replace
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
