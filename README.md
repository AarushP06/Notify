# NOTIFY

NOTIFY (Notification of Obituary & Transfer of Information) is an External Client
Project for Sun Life Financial, developed by five Computer Science students at
Champlain College Saint-Lambert, August 2026 to May 2027 (420-N53-LA).
The application supports public obituary search, matching, investigation and transfer
of confirmed information. Use synthetic development data only; never load real client information.

## Quick start

1. Clone the repository: `git clone https://github.com/AarushP06/Notify.git && cd Notify`.
2. Copy `.env.example` to `.env` (`cp .env.example .env`, or `Copy-Item .env.example .env` in PowerShell) and set `POSTGRES_USER` and `POSTGRES_PASSWORD`.
3. [Generate and trust a local certificate](docs/getting-started.md#generate-and-trust-a-local-certificate-ntf-7).
4. Run `docker compose up --build -d --wait --wait-timeout 180`.
5. Open [https://localhost:8443](https://localhost:8443). HTTP on port 8080 redirects there.

## Table of contents

- [Getting started](docs/getting-started.md) — clean setup, local certificates, container lifecycle and database permissions.
- [Architecture](docs/architecture.md) — stack and repository structure.
- [Development](docs/development.md) — run the backend in IntelliJ and the frontend in Vite.
- [Configuration](docs/configuration.md) — environment variables and secrets management.
- [Authentication](docs/authentication.md) — registration, sign-in, sign-out and HTTPS session boundaries.
- [HTTPS security](docs/https-security.md) — verification, browser tests and deployment TLS.
- [Features](docs/features.md) — statistics, transfer destinations and notice search.
- [Testing](docs/testing.md) — backend and frontend test and build commands.
- [CI/CD](docs/ci-cd.md) — GitHub Actions jobs and publishing.
- [Database migrations](docs/database-migrations.md) — Flyway naming and migration rules.
- [Troubleshooting](docs/troubleshooting.md) — common setup and runtime issues.
- [Contributing](docs/contributing.md) — branch, commit, PR label and review conventions.

## Team 1

Aarush Patel, Ryan Liautaud, Noah Bouffard, Adam Benikhlef and Nathan Toko.
Supervisor: Patrice Liautaud.
Milestone 2 documents, domain diagrams and Figma designs will be added under
`docs/` by the team.
