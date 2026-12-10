## Jira Ticket

**NTF-7 — US-07.2: Serve everything over HTTPS**

**Sprint:** Sprint 1  
**Branch:** `feature/NTF-7-https-security`  
**Tiers:** Infrastructure, backend configuration, frontend testing and development tooling

## User Story

As Sun Life, I want all traffic encrypted so that client data cannot be read on the network.

## Description

Configured HTTPS for NOTIFY's public entry point using Caddy. HTTP requests receive a canonical 308 redirect to HTTPS while preserving their paths and query parameters. The compiled React frontend and backend API share the HTTPS origin.

Caddy provides TLS termination without adding a Java keystore or another application connector. Spring Boot and PostgreSQL have no published ports in the default Compose stack. Caddy-to-app HTTP and app-to-PostgreSQL traffic remain unencrypted inside Docker.

Added secure servlet-session cookie defaults while preserving the existing stateless Auth0 authentication flow. Real authenticated-cookie acceptance remains blocked because this flow does not create an application authentication-session cookie.

## Changes Made

- Added Caddy as the Docker stack's public HTTP/HTTPS entry point.
- Implemented canonical 308 redirects preserving paths and query parameters.
- Restricted TLS to TLS 1.2 and TLS 1.3.
- Added read-only mounts for external certificates and private keys.
- Removed public Spring Boot port publishing and isolated PostgreSQL on an internal network.
- Sanitized client forwarding headers before constructing trusted HTTPS proxy headers.
- Enabled Spring forwarded-header handling only within the Compose trust boundary.
- Configured servlet cookies as Secure, HttpOnly, SameSite=Lax and host-only Path=/.
- Preserved the existing session timeout, authentication, role policies and migrations.
- Added Referrer-Policy and configurable HTTPS-only HSTS without preload or includeSubDomains.
- Added actual embedded Tomcat session-cookie configuration tests.
- Added two Playwright E2E scenarios running on desktop Chromium and Pixel 7 Chromium emulation.
- Added JaCoCo backend coverage and V8 frontend coverage reporting.
- Updated CI smoke tests for trusted HTTPS and desktop/mobile E2E checks.
- Preserved local IDE development and added a configurable Vite API proxy target.
- Updated environment examples, Git/Docker exclusions and cross-platform README instructions.
- Updated Hibernate to patched 7.4.17.Final and removed unnecessary exception declarations.

## Acceptance Criteria

### Scenario 1: Secure connection

Given the deployed application, when a user opens it over HTTP, then the user is redirected to HTTPS.

- [x] Verified in the local Docker Compose deployment.
- [x] HTTP returns 308 with the correct HTTPS destination.
- [x] Redirects preserve request paths and query parameters.
- [x] HTTPS serves the frontend and database-backed API without redirect loops.
- [x] Local certificate trust, validity and hostname validation succeed.
- [x] Direct published-port access cannot bypass Caddy to reach Spring Boot.
- [ ] Verify the actual public deployment with its recognized-CA certificate.

**Local evidence:** `http://localhost:8080/api/status?ntf=7&value=a%20b` returned **308** to `https://localhost:8443/api/status?ntf=7&value=a%20b`, followed by **200** with application and database UP.

### Scenario 2: Secure cookies

Given a signed-in user, when the session cookie is set, then it is marked Secure and HttpOnly.

- [x] Configure secure servlet-session cookie defaults.
- [x] Verify actual test-only Tomcat `JSESSIONID` serialization includes Secure, HttpOnly and SameSite=Lax.
- [ ] Verify flags on a real authenticated application-session cookie.

**Status: BLOCKED for authenticated acceptance.** The current Auth0 SPA uses bearer JWTs and a stateless API. It does not issue an application-managed authentication-session cookie. Test-only servlet configuration evidence does not fulfill signed-in-session acceptance. Coordinate the session requirement and an authorized synthetic test account with NTF-4/NTF-21.

## Testing

| Test | Result |
| --- | --- |
| Backend Maven verification | 46/46 passed |
| Focused security tests after final exception cleanup | 15/15 passed |
| Frontend automated tests | 30/30 passed |
| Frontend clean dependency installation | Passed |
| Frontend linting | Passed |
| Frontend production build | Passed |
| Playwright TypeScript checks | Passed |
| Desktop Chromium E2E | 2/2 passed |
| Pixel 7 Chromium emulation E2E | 2/2 passed |
| Docker Compose base/development configuration | Passed |
| Docker image build and stack startup | Passed |
| Application, proxy and database health checks | Passed |
| PostgreSQL connectivity and Flyway migrations | Passed |
| HTTP redirect and path/query preservation | Passed |
| Forwarded-header spoof resistance | Passed |
| TLS 1.2 and TLS 1.3 certificate validation | Passed |
| TLS 1.0 and TLS 1.1 rejection | Passed |
| Backend line coverage | 94.81% |
| Frontend line coverage | 86.02% |
| GitHub-hosted CI | Not verified in this session; check PR workflow results |
| Real Auth0 authenticated-session cookie | Blocked |
| Public deployment TLS | Not verified |

E2E verification: **4 executed, 4 passed, 0 failed, 0 skipped**. Mobile testing used browser emulation, not physical hardware. Tests used normal certificate validation with a trusted local CA.

## How to Test

1. Check out `feature/NTF-7-https-security`.
2. Configure `.env` according to the [getting started guide](../../docs/getting-started.md).
3. Generate and trust the localhost development certificate using the [mkcert instructions](../../docs/getting-started.md#generate-and-trust-a-local-certificate-ntf-7).
4. Start Docker Desktop.
5. From the repository root, run:

   ```powershell
   docker compose config --quiet
   docker compose up --build -d --wait --wait-timeout 180
   docker compose ps
   ```

6. Open **http://localhost:8080** and verify redirection to **https://localhost:8443**.
7. Inspect the certificate and navigate through the application.
8. Check the redirect and database-backed API:

   ```powershell
   curl.exe -I 'http://localhost:8080/api/status?ntf=7&value=a%20b'
   Invoke-RestMethod https://localhost:8443/api/status
   ```

9. From the repository root, run the backend and frontend checks:

   ```powershell
   cd notify-backend
   .\mvnw.cmd -B -ntp verify
   cd ../frontend
   npm ci
   npm run lint
   npm test
   npm run build
   npm run test:coverage
   $env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
   npx playwright install chromium
   npm run test:e2e
   ```

10. After the authentication dependency is resolved, verify authorized sign-in/logout and inspect the real application-session cookie's flags without exposing its value.

## Known Limitations

- Real authenticated application-session cookie verification remains blocked on the authentication architecture and authorized test setup.
- The Auth0 owner must add the HTTPS origin to Allowed Callback URLs, Allowed Logout URLs and Allowed Web Origins. The current callback/logout destination is `window.location.origin`.
- Public deployment requires an actual hostname, recognized-CA certificate and external certificate renewal; no public deployment TLS verification is claimed.
- Internal proxy-to-app and application-to-database connections remain unencrypted.
- Explicit loopback-only HTTP development workflows remain available.
- GitHub-hosted CI results must be checked on the PR.
- The existing frontend bundle-size warning remains documented.
- Windows Schannel curl may lack revocation information for the local mkcert CA; trusted PowerShell, Python and strict browser checks independently validated TLS without permanent validation exceptions.

## AI Use Disclosure

**Tools:** ChatGPT and OpenAI Codex.  
**Purpose:** Architecture evaluation, implementation, troubleshooting, testing, documentation and code review.  
**Level of use:** Extensive.

Codex used PowerShell, Maven, npm, Docker, Playwright, a temporary Python TLS probe and official documentation. No real client data or unauthorized external Auth0 changes were used.

## Reviewer Checklist

- [ ] Code reviewed.
- [ ] Trusted local HTTPS startup verified.
- [ ] HTTP redirects and forwarding-header sanitization verified.
- [ ] Backend and frontend tests verified.
- [ ] Desktop and mobile E2E tests verified.
- [ ] Secure servlet-cookie configuration reviewed.
- [ ] Authentication acceptance dependency resolved before marking NTF-7 Done.
- [ ] No sensitive credentials, private keys or generated artifacts committed.
- [ ] GitHub Actions passed.
- [ ] Public deployment TLS verified before release.
- [ ] Approved for merge.
