# feat(NTF-5): Keep secrets out of the code

## Jira and user story

**NTF-5 / US-07.1**, Epic NTF-55, Sprint 1, MVP.
As a developer, I want passwords and keys kept in environment variables so that
they are never committed to the repository.

## Description and changes

Starting Notify without a database credential now fails before the connection pool
or Flyway can use it. Missing, empty and whitespace-only values identify the affected
variable without logging its value. Valid environment configuration and initialized
Testcontainers service connections continue to work.

- Validate effective JDBC connection details with one small Spring bean post-processor.
- Keep blank datasource placeholders so the validator owns the actionable error.
- Make root and frontend environment examples contain variable names only.
- Restrict Vite exposure to the three existing public Auth0 settings.
- Remove raw Auth0 error bodies/messages from logs; retain existing registration behavior.
- Generate isolated test credentials and the CI smoke-test password.
- Extend private-key/IDE exclusions and add a local redacted Gitleaks scan to the existing backend CI job.
- Reuse Playwright desktop/mobile projects; add one NTF-5 browser scenario and an isolated Docker verification runner.
- Document variable inventory, IntelliJ/Compose setup, deployment injection and incident handling.

Compose already requires database credentials with required-variable interpolation;
its volumes, health checks, Auth0 configuration and NTF-7 TLS architecture are preserved.
Auth0 currently uses SPA sign-up and JWT validation: neither needs a client secret.
There is no Management API integration to make mandatory.

## Acceptance criteria

| Scenario | Result | Evidence |
| --- | --- | --- |
| No secrets in repository | PASS | Gitleaks scans tracked/intended source and all local history; policy tests check private files and names-only examples; built assets and browser responses exclude generated backend markers |
| Missing secret | PASS | Actual Java main subprocesses and packaged Docker image fail for missing/empty/whitespace database password; packaged image exits 1 and names POSTGRES_PASSWORD without values |

## Testing results

- Windows Maven wrapper `verify`: 77 tests, zero failures/errors/skips; PostgreSQL/Flyway and existing security/registration tests included.
- Frontend: `npm ci`, lint, 30 unit tests and production build passed.
- Coverage measured separately: see the review evidence for exact JaCoCo/V8 results and limits.
- Desktop Chromium: 3/3 passed; Pixel 7 Chromium emulation: 3/3 passed.
- One new browser scenario, two project executions; two existing HTTPS cases retained unchanged.
- Docker image build and isolated proxy/app/database health checks passed.
- Missing, empty and whitespace password attempts on the packaged image each exited 1.
- Compose quiet validation passed with valid generated credentials and rejected missing/empty password.
- Every emitted frontend artifact excluded synthetic backend and forbidden VITE markers; image metadata/history and stack logs excluded those markers.
- An exported scratch build context excluded local dotenv files, TLS material, Git metadata and generated outputs.
- Original Notify containers remained healthy and its database volume remained present; only the randomly named test project's volume was removed.

## Secret-scanning results

Gitleaks 8.30.1 (official release checksum verified) found no leaks in the final
tracked/intended file snapshot or all locally available history. The checkout is
not shallow: 28 reachable commits, with 21 non-merge commits scanned by Gitleaks.
The ignored local database credential was additionally compared against history
patches in memory: no matches, and no value was printed. No actual credential
requiring rotation was identified. Public Auth0 identifiers and mock-only fixtures
were distinguished from secrets. No scanner allowlist or external scanning service
was introduced. The scanner detected a generated synthetic GitHub-shaped token in
an isolated temporary directory, with redacted output, and removed the fixture.

## Startup validation evidence

All three packaged-image failure cases produced exit status **1** and this message:

```text
Missing required environment variable: POSTGRES_PASSWORD. Set it before starting Notify.
```

No configured marker appeared in the captured output. The Java subprocess tests
also verify multiple missing names, early failure before pool/migration activity,
and successful real database-backed HTTP readiness with valid generated credentials.

## How to test

From the repository root, with Java 21, Docker, Node 24, Python and Gitleaks available:

```powershell
python scripts/scan-secrets.py --self-test --history
cd notify-backend
.\mvnw.cmd -B -ntp verify
cd ../frontend
npm ci
npm run lint
npm test
npm run build
cd ..
$env:NODE_EXTRA_CA_CERTS = Join-Path (mkcert -CAROOT) 'rootCA.pem'
python scripts/verify-secrets-e2e.py
```

The E2E runner needs existing trusted localhost PEM files and installed Playwright
Chromium (`npx playwright install chromium` from frontend). It generates its own
credentials, ports and Compose project without loading `.env`. Linux/macOS can use
`python3`, `./mvnw` and their normal shell environment syntax.

## Known limitations

- No real Auth0 tenant access, production deployment, or hosted GitHub Actions execution was performed.
- Browser mobile coverage is Chromium device emulation, not physical hardware or mobile Safari.
- Existing Auth0 SDK token storage behavior is preserved; backend credential exclusion is what this ticket verifies.
- Gitleaks and manual review cannot guarantee detection of every possible credential. History scope is local refs.
- Main explicitly preserves exit status 1 after startup failure under DevTools; a dedicated subprocess regression test covers IDE/development launch semantics.
- Existing Vite chunk-size, Mockito dynamic-agent and optional Maven metadata 401 warnings are documented; none prevented verification.
- The unrelated pre-existing NTF-7 PR template is excluded from this ticket's proposed change set.

## AI use disclosure

OpenAI Codex assisted repository inspection, implementation, tests, local execution,
audit and documentation. Reported results came from actual local commands. Noah
Bouffard must review the code and evidence before submission. No commit, push,
history rewrite, external credential change or PR creation was performed.

## Reviewer checklist

- [ ] Verify the final diff contains only NTF-5 changes and preserves concurrent work.
- [ ] Confirm both templates contain empty assignments only and `.env` stays ignored.
- [ ] Re-run scanner self-test and review redacted source/history results.
- [ ] Re-run Maven and confirm missing/blank credential startup failures.
- [ ] Re-run frontend and desktop/mobile browser checks with the isolated runner.
- [ ] Confirm no confidential build arguments or frontend variables were introduced.
- [ ] Confirm Auth0 roles, simulated development users and NTF-7 HTTPS remain intact.
- [ ] Review production credential provisioning and administrator rotation instructions.
