[← Back to README](../README.md)

# Architecture

```text
Browser HTTP :8080 -> Caddy -> 308 HTTPS :8443
Browser HTTPS :8443 -> Caddy (TLS) -> Spring Boot :8080 -> PostgreSQL :5432
                                    React + /api         named volume
```

- React 19 + TypeScript + Vite, npm lockfile and ESLint.
- Existing Spring Boot 4.2.0 project, Java 21 (Temurin) and Maven Wrapper 3.10.2.
- Spring Web MVC, Bean Validation, Spring Data JPA and PostgreSQL JDBC.
- Flyway migrations; Hibernate validates the schema (`ddl-auto: validate`).
- Docker multi-stage build compiles React into the executable Spring Boot JAR.
- Compose starts `proxy` (Caddy), `app` (web UI + API) and `db` (PostgreSQL 17).
- Only Caddy publishes host ports (loopback by default). App and proxy share the
  `edge` network; app and database share the internal `notify` network.
- TLS protects browser traffic. **Caddy-to-app HTTP and app-to-PostgreSQL traffic
  are unencrypted inside Docker.** Container/host administrators are trusted.
- Auth0 handles client logins (NTF-4); the API accepts Auth0 access tokens (JWT).
- GitHub Actions builds, tests and publishes the app image (NTF-28).

There is no separate frontend server in the production stack. Java serves the UI
and API from the same origin, so the frontend uses relative `/api` URLs. The Vite
server is used only during frontend development.

## Repository structure

```text
Notify/
├── .dockerignore
├── .env.example
├── .gitattributes
├── .gitignore
├── Dockerfile
├── compose.yaml
├── compose.dev.yaml                 # optional localhost database access
├── frontend/
│   ├── package.json
│   ├── package-lock.json
│   ├── eslint.config.js
│   ├── index.html
│   ├── tsconfig*.json
│   ├── vite.config.ts
│   └── src/
│       ├── App.tsx
│       ├── App.test.tsx
│       ├── index.css
│       ├── main.tsx
│       └── test/setup.ts
└── notify-backend/
    ├── .mvn/wrapper/maven-wrapper.properties
    ├── mvnw / mvnw.cmd
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/notify/
        │   │   ├── NotifyBackendApplication.java
        │   │   └── infrastructure/StatusController.java
        │   └── resources/
        │       ├── application.yaml
        │       └── db/migration/V1__initialize_database.sql
        └── test/java/com/notify/
            ├── NotifyBackendApplicationTests.java
            └── infrastructure/StatusControllerTests.java
```
