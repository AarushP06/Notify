[← Back to README](../README.md)

# CI/CD

## CI/CD pipeline

`.github/workflows/ci-cd.yml` (NTF-28) runs on pushes to `main` and on pull requests to
`main`, using the same commands as above:

1. **Frontend** - `npm ci`, lint, unit tests and build.
2. **Backend** - `./mvnw verify` (tests use Testcontainers on the runner's Docker).
3. **Smoke test** - generates a trusted localhost certificate, builds the image,
   starts Compose, checks HTTP/HTTPS `/api/status`, and runs desktop/mobile E2E.
4. **Deploy** - only on `main` and only if all earlier jobs pass: publishes the
   image to `ghcr.io/aarushp06/notify` tagged `latest` and with the commit SHA.

If any step fails, later jobs are skipped, so nothing is deployed, and the run
summary lists which job failed. GitHub also emails the person who pushed.
