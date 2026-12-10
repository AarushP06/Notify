# NOTIFY

| Service | Endpoint | Status |
|---|---|---|
| Web app (local) | https://localhost:8443 | – |
| Backend API health (local) | https://localhost:8443/api/status | – |
| CI/CD pipeline | [GitHub Actions](https://github.com/AarushP06/Notify/actions/workflows/ci-cd.yml) | ![CI/CD](https://github.com/AarushP06/Notify/actions/workflows/ci-cd.yml/badge.svg?branch=main) |
| Container image | ghcr.io/aarushp06/notify | – |

## Table of contents

Champlain External Client Project 420-N53-LA Notify repo

- [NOTIFY](#notify)
  - [About](#about)
  - [Getting Started](#getting-started)
  - [Development Notes](#development-notes)
- [Environment Setup](docs/environment.md)
- [Running the Application with Docker](docs/running-project.md)
- [Architecture and Repository Structure](docs/architecture.md)
- [Developing in IntelliJ and Vite](docs/development.md)
- [Authentication with Auth0](docs/authentication.md)
- [HTTPS and TLS](docs/https.md)
- [Features](docs/features.md)
- [Testing and Coverage](docs/testing.md)
- [CI/CD Pipeline](docs/ci-cd.md)
- [Database Migrations](docs/database-migrations.md)
- [Troubleshooting](docs/troubleshooting.md)

## About

NOTIFY (Notification of Obituary & Transfer of Information) is an External Client
Project for Sun Life Financial, developed by five Computer Science students at
Champlain College Saint-Lambert, August 2026 to May 2027 (420-N53-LA).

The application supports public obituary search, matching, investigation and transfer
of confirmed information.

## Getting Started

1. **Set up the environment** – Copy `.env.example` to `.env` and set `POSTGRES_USER` and `POSTGRES_PASSWORD` as described in [Environment Setup](docs/environment.md).
2. **Run the application** – Generate a local certificate, then start the stack with Docker Compose using [Running the Application with Docker](docs/running-project.md).
3. **Learn the architecture** – Review the stack and repository layout in [Architecture and Repository Structure](docs/architecture.md).
4. **Test thoroughly** – Run the backend, frontend and browser checks in [Testing and Coverage](docs/testing.md).
5. **Submit for review** – Open a PR to `main`; it needs approval and passing backend, frontend and Docker checks before merging. See the [CI/CD Pipeline](docs/ci-cd.md).

## Development Notes

Use synthetic development data only; never load real client information.
