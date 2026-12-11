# feat(NTF-7): Enforce HTTPS and secure session cookies

## Jira and user story

NTF-7 / US-07.2, E07 Security and Privacy (NTF-55), Sprint 1 MVP.
As Sun Life, I want all traffic encrypted so that client data cannot be read on
the network. This change encrypts the public browser connection; internal
container and database connections remain unencrypted.

## Description and changes

Opening HTTP now returns a canonical 308 HTTPS redirect with the original path
and query. Caddy terminates TLS 1.2/1.3 and proxies both the compiled React UI and
API to Spring Boot. App and database ports are not published. PostgreSQL remains
on an internal Docker network with the existing named volume.

- Add a Caddy entry point with read-only external PEM mounts and a health check.
- Sanitize client forwarding headers before constructing canonical HTTPS headers.
- Enable Spring Boot 4.2 forwarded-header handling only in the Compose trust boundary;
  bind host/IDE development to loopback and ignore forwarded headers there.
- Default servlet cookies to Secure, HttpOnly, SameSite=Lax and host-only Path=/;
  preserve the existing session timeout and stateless JWT authentication.
- Preserve Spring security headers, add Referrer-Policy and use HTTPS-only HSTS
  with max-age=0 locally and an explicit deployment opt-in (no preload/subdomains).
- Remove unnecessary checked-exception declarations and align Hibernate modules
  on patched 7.4.17.Final for CVE-2026-133442 through Boot's hibernate.version property.
- Add embedded Tomcat cookie tests, two Playwright cases on desktop/mobile profiles,
  JaCoCo/V8 reports, certificate/artifact exclusions and HTTPS CI smoke/E2E steps.
- Preserve the IDE database override and allow Vite to proxy to the trusted HTTPS API.
- Document cross-platform certificates, Auth0 origins, deployment and limitations.

## Architecture decision

No existing proxy/ingress was present. Caddy handles TLS, HTTP redirects and one
frontend/API origin with one service, without introducing a Java keystore or
extra connector. Mounted PEM files work with developer mkcert certificates or
an externally managed recognized-CA full chain; no public hostname is assumed.
The certificate owner must provision and renew deployment certificates.
Caddy-to-app HTTP and app-to-PostgreSQL traffic are unencrypted. Trusted Docker
networks and unpublished ports are the forwarding trust boundary.

## Acceptance criteria

| Scenario | Status | Actual evidence |
| --- | --- | --- |
| HTTP redirects to HTTPS | PASS locally | HTTP /api/status?ntf=7&value=a%20b -> 308 -> https://localhost:8443/api/status?ntf=7&value=a%20b -> 200; valid local CA/hostname; browser redirect once on both profiles |
| Signed-in session cookie is Secure and HttpOnly | BLOCKED | Auth0 SPA + stateless JWT API has no application authentication session cookie. Actual test-only Tomcat JSESSIONID serialization has Secure, HttpOnly and SameSite=Lax; this is configuration evidence, not authenticated-session evidence. |

No public/deployed production TLS or real Auth0 login/logout verification is claimed.

## Actual testing results

- Maven wrapper verify: **46 passed, 0 failed/errors/skipped**, including 3 new tests;
  PostgreSQL Testcontainers and Flyway checks passed.
- Frontend: npm ci, lint, 30 unit tests and production build passed; coverage run
  also passed all 30 tests. Playwright TypeScript checks passed.
- Playwright: **4 executed, 4 passed, 0 failed/skipped**; desktop Chromium 2/2,
  Pixel 7 Chromium emulation 2/2. Tests use the actual running proxy/app/database
  with certificate-error exceptions disabled and the development CA trusted.
- Compose base/development configuration, image build, startup and all health
  checks passed. App/database PortBindings are empty. Existing volume preserved;
  both migration versions are successful.
- TLS certificate SAN localhost/127.0.0.1/::1 verified; TLS 1.2 and 1.3 negotiated
  with CA and hostname validation; TLS 1.0/1.1 rejected by server protocol alerts.
- PowerShell HTTPS returned 200 with application/database UP using normal OS
  trust. Windows Schannel curl's missing local-CA revocation data is documented;
  no permanent TLS exception was introduced.
- JaCoCo: **94.81% lines**, **93.93% instructions**, **69.57% branches**.
  V8 frontend: **86.02% lines**, **81.09% statements**, **79.33% branches**.
- Diff whitespace, intended-file secret checks and generated-artifact exclusions reviewed.
  GitHub-hosted Actions changes have not been executed on a runner yet.

## Instructions to test

Follow the [local certificate setup](getting-started.md#generate-and-trust-a-local-certificate-ntf-7), then from the repository root:

```powershell
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 180
curl.exe -I 'http://localhost:8080/api/status?ntf=7&value=a%20b'
Invoke-RestMethod https://localhost:8443/api/status
cd notify-backend
.\mvnw.cmd -B -ntp verify
cd ../frontend
npm ci
npm run lint
npm test
npm run build
$env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
npx playwright install chromium
npm run test:e2e
npm run test:coverage
```

## Known limitations and dependencies

- Coordinate application-session requirements and authorized real sign-in checks
  with NTF-4/NTF-21. No fake production login or cookie was added.
- Auth0 owner must add https://localhost:8443 (and the actual deployed HTTPS origin)
  to Allowed Callback URLs, Allowed Logout URLs and Allowed Web Origins. The
  current callback/return URL is the origin with no additional path.
- Deployment/NTF-28 owner must provide hostname, recognized-CA certificate renewal
  and public 80/443 routing. GHCR image publishing alone does not verify deployment.
- Local IDE/Vite HTTP workflows remain explicit loopback-only development modes.
- Internal encryption and production database account/secrets work remain separate.
- Existing Vite bundle-size warning remains; npm reported a blocked dependency
  postinstall for browser-tabs-lock, but all builds/tests passed without enabling it.

## AI use disclosure

Substantial use of OpenAI Codex to inspect the repository, choose the architecture,
implement configuration/tests/docs, diagnose failures and prepare this description.
Codex ran PowerShell, Maven, npm, Docker, Playwright and a temporary Python TLS
probe, and consulted official Caddy, Spring Boot and mkcert sources. No subagents
were used. No real client data, Auth0 credentials or external dashboard changes
were used. No commit, push, merge or PR creation was performed.

## Reviewer checklist

- [ ] Review forwarding-header sanitization and unpublished app/database ports.
- [ ] Run trusted local TLS, desktop/mobile E2E and existing test suites.
- [ ] Confirm no keys, credentials, generated output or unrelated business changes.
- [ ] Review Auth0 HTTPS origin changes with the authentication owner.
- [ ] Resolve the application-session acceptance dependency before marking NTF-7 Done.
- [ ] Verify actual deployment TLS/renewal and GitHub-hosted CI before release.
