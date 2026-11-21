# syntax=docker/dockerfile:1.7

FROM node:22-alpine AS frontend-build
WORKDIR /app/frontend
ARG GITHUB_ACTOR=x-access-token
COPY frontend/package*.json ./
COPY frontend/ ./
RUN --mount=type=secret,id=github_token,required=true \
	set -eu; \
	token="$(cat /run/secrets/github_token)"; \
	npm config set "//npm.pkg.github.com/:_authToken" "$token"; \
	npm ci; \
	rm -f /root/.npmrc; \
	npm run build

FROM eclipse-temurin:25-jdk AS backend-build
WORKDIR /app
ARG GITHUB_ACTOR=x-access-token
COPY backend/ ./backend/
COPY --from=frontend-build /app/frontend/dist/ ./backend/src/main/resources/static/
WORKDIR /app/backend
RUN sed -i 's/\r$//' ./gradlew && chmod +x ./gradlew
RUN --mount=type=secret,id=github_token,required=true \
	set -eu; \
	GITHUB_TOKEN="$(cat /run/secrets/github_token)" \
	GITHUB_ACTOR="$GITHUB_ACTOR" \
	./gradlew bootJar --no-daemon

FROM eclipse-temurin:25-jre-jammy AS application
RUN apt-get update \
	&& apt-get install -y --no-install-recommends curl \
	&& rm -rf /var/lib/apt/lists/* \
	&& useradd --system --uid 10001 --create-home app \
	&& mkdir -p /data \
	&& chown app:app /data
WORKDIR /app
COPY --from=backend-build /app/backend/build/libs/app.jar /app/app.jar
USER app
EXPOSE 18440
HEALTHCHECK --interval=10s --timeout=3s --start-period=90s --retries=12 \
	CMD curl --fail --silent http://localhost:18440/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
