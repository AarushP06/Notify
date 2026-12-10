[← Back to README](../README.md)

# Development

## Develop the backend in IntelliJ

Additional tools: Java 21 (Eclipse Temurin recommended), IntelliJ IDEA and Docker.
Use the committed Maven Wrapper; a separate Maven installation is unnecessary.

1. Stop the containerized entry point and application to free port 8080:
   `docker compose stop proxy app`.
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
This is an explicitly local HTTP development workflow, not the deployment entry
point or the HTTPS acceptance environment. The IDE backend binds to loopback and
ignores forwarding headers. To use the containerized HTTPS API instead, configure
the Vite proxy and Node CA trust before `npm run dev`:

```powershell
$env:VITE_API_PROXY_TARGET = 'https://localhost:8443'
$env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
npm run dev
```

Linux/macOS: `VITE_API_PROXY_TARGET=https://localhost:8443 NODE_EXTRA_CA_CERTS="$(mkcert -CAROOT)/rootCA.pem" npm run dev`.
The UI checks the connection on load and on retry, with a five-second timeout.
