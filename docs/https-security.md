[← Back to README](../README.md)

# HTTPS security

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
npm run test:e2e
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
NODE_EXTRA_CA_CERTS="$(mkcert -CAROOT)/rootCA.pem" npm run test:e2e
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

## Deployment TLS requirements and scope

Caddy was chosen over Nginx (more explicit TLS plumbing) and native Spring TLS
(additional HTTP connector/keystore handling) because one small config can handle
TLS, redirection and a shared React/API origin. Mounted PEMs support an existing
platform/CA without assuming a public domain or introducing ACME infrastructure.
See [Caddy TLS](https://caddyserver.com/docs/caddyfile/directives/tls),
[proxy headers](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy)
and [Spring Boot 4.2 properties](https://docs.spring.io/spring-boot/appendix/application-properties/index.html).

For a deployment, obtain a recognized CA certificate for the actual hostname
using the deployment platform or an approved CA process. Set `PUBLIC_HOST` to
that hostname, `APP_BIND_ADDRESS=0.0.0.0`, `APP_PORT=80`, `HTTPS_PORT=443`, and
`TLS_CERT_FILE`/`TLS_KEY_FILE` to protected host files (full certificate chain plus
private key). Keep keys outside Git and the image, restrict host permissions and
renew them through the certificate owner. Recreate `proxy` after replacing mounted
certificate files: `docker compose up -d --force-recreate proxy`. This implementation
does not automatically renew mounted certificates. Permit only public TCP 80/443;
keep app and database unpublished. TLS is restricted to 1.2 and 1.3.

After validating deployment and renewal, the owner may opt into `HSTS_MAX_AGE=3600`
and gradually increase it; it affects all ports of the hostname. Do not enable
preload or includeSubDomains without a separate domain-wide review. Production
database accounts/secrets (NTF-6 dependencies), Auth0 origin changes (NTF-4/NTF-21)
and deployed certificate provisioning (NTF-28/deployment owner) remain coordinated
work. Publishing an image to GHCR is not a deployed HTTPS environment; no
production TLS verification is claimed.

From the repository root:

```sh
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 180
```

The Docker image build skips backend tests because it does not mount the host
Docker daemon. Run Maven tests separately as above.
