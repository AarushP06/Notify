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
