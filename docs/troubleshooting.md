[← Back to README](../README.md)

# Troubleshooting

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
- **Port 8080/8443 busy:** stop the other process/container or set `APP_PORT=8081`
  and/or `HTTPS_PORT=8444` in `.env`, then run `docker compose up -d`.
  The canonical redirect and proxy headers use HTTPS_PORT. Update Auth0 allowed
  origins, E2E origins and the Vite HTTPS proxy target when changing it.
- **Certificate untrusted:** run `mkcert -install`, restart the browser and verify
  the mounted certificate SAN matches PUBLIC_HOST. For Node API clients set
  NODE_EXTRA_CA_CERTS before starting the process. On Windows use
  TRUST_STORES=system if Java's protected cacerts store rejects mkcert. Never
  work around this with permanent validation exceptions.
- **Redirect loop/wrong origin:** use the configured HTTPS_PORT and PUBLIC_HOST;
  confirm only proxy publishes ports and `SERVER_REQUEST_HEADER_FORWARDED_STRATEGY`
  is `framework` for the Compose app. Check `docker compose logs proxy app`.
  Do not add another proxy without reviewing the forwarding trust boundary.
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
