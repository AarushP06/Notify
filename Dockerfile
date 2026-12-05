# syntax=docker/dockerfile:1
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

FROM eclipse-temurin:21-jdk-jammy AS backend-build
WORKDIR /build/backend
COPY notify-backend/.mvn/ .mvn/
COPY notify-backend/mvnw notify-backend/pom.xml ./
RUN sh ./mvnw -B -ntp dependency:go-offline
COPY notify-backend/src/main/ src/main/
COPY --from=frontend-build /build/frontend/dist/ src/main/resources/static/
# Tests run separately with Docker available for Testcontainers.
RUN sh ./mvnw -B -ntp -DskipTests package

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
