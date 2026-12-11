[← Back to README](../README.md)

# Testing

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

## HTTPS verification, browser tests and coverage

Keep the HTTPS Compose stack running. These commands validate the certificate;
do not add `-k`, disable browser TLS validation or set `NODE_TLS_REJECT_UNAUTHORIZED=0`.

Windows PowerShell, from the repository root:

```powershell
$caFile = Join-Path (mkcert -CAROOT) 'rootCA.pem'
curl.exe -I 'http://localhost:8080/api/status?ntf=7&value=a%20b'
Invoke-WebRequest -UseBasicParsing 'https://localhost:8443/api/status?ntf=7&value=a%20b' | Select-Object StatusCode, Headers
certutil -dump .certs/localhost.pem
docker compose port app 8080
docker compose port db 5432
cd frontend
$env:NODE_EXTRA_CA_CERTS = $caFile
npx playwright install chromium
npm run test:e2e -- https.spec.ts
```

Expected: HTTP **308**, Location
`https://localhost:8443/api/status?ntf=7&value=a%20b`, then HTTPS **200**.
The two `compose port` commands should report no published port in default mode
(they may exit nonzero because nothing is published). `compose.dev.yaml` only
publishes PostgreSQL on loopback for IDE development.

The HTTPS PowerShell examples use normal Windows certificate trust after
`mkcert -install`, without a certificate-validation callback or bypass. Windows
Schannel curl (including some Git for Windows builds) can fail with "revocation
status is unknown" because this local mkcert CA has no online revocation service.
Use the trusted PowerShell client above and the strict browser tests. Do not
change production revocation policies to accommodate a development CA.

Linux/macOS equivalents:

```sh
curl -I 'http://localhost:8080/api/status?ntf=7&value=a%20b'
curl --fail --cacert "$(mkcert -CAROOT)/rootCA.pem" -i https://localhost:8443/api/status
openssl x509 -in .certs/localhost.pem -noout -dates -ext subjectAltName
cd frontend
npx playwright install chromium
NODE_EXTRA_CA_CERTS="$(mkcert -CAROOT)/rootCA.pem" npm run test:e2e -- https.spec.ts
```

Playwright runs two NTF-7 test cases on **desktop Chromium** and **Pixel 7 Chromium
emulation** (four executions). Assertions cover one HTTP redirect, canonical HTTPS
destination, UI navigation, real database-backed API access, secure context, no
insecure subrequests, path/query preservation, forwarding-header spoof resistance
and security headers. There is no mobile hardware claim or mocked proxy. Node's
API client needs `NODE_EXTRA_CA_CERTS`; Chromium needs the installed OS/NSS CA.
On Linux, install `libnss3-tools` before `mkcert -install`. Test reports and traces
are ignored. With non-default ports/origin, set `E2E_HTTP_ORIGIN` and
`E2E_HTTPS_ORIGIN` to the actual origins without trailing slashes.

Backend: `./mvnw verify` (Windows `.\mvnw.cmd -B -ntp verify`) now generates
`notify-backend/target/site/jacoco/index.html`. From `frontend`, run
`npm run test:coverage` for `coverage/index.html` and `coverage/coverage-summary.json`.
Coverage reports measure application code, not Caddy or browser test logic.
