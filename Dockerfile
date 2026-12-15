# syntax=docker/dockerfile:1
# Optional named context: CI supplies the repository from the successful backend job.
# Direct local Docker builds start with an empty repository and resolve dependencies online.
FROM scratch AS maven-cache
WORKDIR /repository

FROM node:24-bookworm-slim AS frontend-build
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
# Auth0 SPA settings are public values compiled into the browser bundle (NTF-4).
ARG VITE_AUTH0_DOMAIN=""
ARG VITE_AUTH0_CLIENT_ID=""
ARG VITE_AUTH0_AUDIENCE=""
ENV VITE_AUTH0_DOMAIN=$VITE_AUTH0_DOMAIN     VITE_AUTH0_CLIENT_ID=$VITE_AUTH0_CLIENT_ID     VITE_AUTH0_AUDIENCE=$VITE_AUTH0_AUDIENCE
RUN npm run build

# Match the wrapper's Maven version so the verified dependency cache is compatible.
FROM maven:3.10.2-eclipse-temurin-21 AS backend-build
WORKDIR /build/backend
COPY --from=maven-cache /repository/ /root/.m2/repository/
COPY notify-backend/pom.xml ./
ARG MAVEN_OFFLINE=false
RUN if [ "$MAVEN_OFFLINE" != "true" ]; then mvn -B -ntp dependency:go-offline; fi
COPY notify-backend/src/main/ src/main/
COPY --from=frontend-build /build/frontend/dist/ src/main/resources/static/
# Tests run separately with Docker available for Testcontainers.
RUN if [ "$MAVEN_OFFLINE" = "true" ]; then \
        mvn -o -B -ntp -DskipTests package; \
    else \
        mvn -B -ntp -DskipTests package; \
    fi

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 notify \
    && useradd --uid 10001 --gid notify --no-create-home notify
WORKDIR /app
COPY --from=backend-build --chown=notify:notify /build/backend/target/notify-backend-0.0.1-SNAPSHOT.jar app.jar
USER notify:notify
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
