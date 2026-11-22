# ITE4120 Blood Bank

A local, fictional blood-bank application for recording donation attempts,
tracking units, scheduling operations, allocating compatible stock and reviewing
vein-to-vein handling history. The main users are donation staff, operation
schedulers and the central blood-bank authority. Donor and patient data are
fictional; no live registry or hospital system is contacted.

The application uses Spring Boot, React, PostgreSQL and Liquibase. The React UI
and API run together in one application container; PostgreSQL runs in its own
persistent container. Both are started with one Docker Compose command.

| Area | Source |
| --- | --- |
| Confirmed requirements and business tests | `docs/src/specifications/BLOOD.01-blood-bank.md` |
| Blood-bank API and business rules | `backend/src/main/java/ee/taltech/ite4120/bloodbank/` |
| Append-only database migrations | `backend/src/main/resources/bloodbank/db/changelog/` |
| UI and API client | `frontend/src/` |
| Local container stack | `docker/compose.yaml` + `docker/Dockerfile` |

## Run the application

### Quick start (first time, no coding)

1. Install and start Docker Desktop.
2. Create a GitHub **classic** token with `read:packages` scope.
3. In the repository root, create local environment settings once:

   ```powershell
   Copy-Item .env.example .env -Force
   notepad .env
   ```

4. In `.env`, fill these two values, save, and close Notepad:
   - `GITHUB_ACTOR=your-github-username`
   - `GITHUB_TOKEN=your-classic-token`
5. Start the app from the repository root:

   ```powershell
   docker compose -f docker/compose.yaml up --build -d
   ```

6. Open the app:
   - `http://localhost:18440/bloodbank/operations`

If the browser shows an old auth page, refresh once with `Ctrl+F5`.

The Compose stack runs the application UI/API in one container and PostgreSQL
in another. `docker compose down` stops both while preserving data;
`docker compose down -v` permanently deletes the database and settings volumes.

| What | Where |
| --- | --- |
| Blood Bank UI | http://localhost:18440/bloodbank/operations |
| Inventory | http://localhost:18440/bloodbank/units |
| Donations and fictional donors | http://localhost:18440/bloodbank/donations · `/bloodbank/donors` |
| Blood Bank-only Swagger UI | http://localhost:18440/swagger-ui.html |
| Health | http://localhost:18440/actuator/health |
| PostgreSQL (local development) | localhost:18520 · `scripts/psql` |
| Documentation book (optional) | `scripts/run-docs` → http://localhost:18740 |

Liquibase seeds 14 fictional donors and donation attempts, 11 traceable units,
15 operations and four surgery rooms. Two donors have attempts older than both
cooldown and warning windows, so they can be selected for a new donation
immediately. The schedule is `+5, +5, +2, +2, +1, 0, 0, 0, -1, -2, -2, -2,
-2, -5, -5`, placing today in the middle. Other examples show shortages,
transfused/returned units, quarantine and pending disposal. Only planned
operations show allocation boxes, including delayed past-dated plans.

Signed in automatically as a mock user; the API accepts
`Authorization: Bearer <any-username>` in local mode. The database is
persistent in Docker volumes. Remove data only with `docker compose down -v`.

## Verification

```powershell
# Backend integration/business tests and migrations from an empty Testcontainers database
cd backend; .\gradlew.bat test --console=plain

# Frontend presentation tests, typecheck and production build
cd ..\frontend; npm test; npm run build

# Formatted-SQL migration grammar
cd ..; .\scripts\check-changesets.ps1
```

The checks run in CI (`.github/workflows/verify.yml`). The backend suite covers
Blood Bank business rules, demo data and the generated OpenAPI surface. The
frontend tests cover allocation indicators and friendly blood-type labels.

## Documentation

Start with the [confirmed specification](docs/src/specifications/BLOOD.01-blood-bank.md)
and [user story](docs/src/user-stories/BLOOD-US-001.md). Read the [API](docs/src/manuals/bloodbank-api.md),
[database](docs/src/manuals/bloodbank-database.md), [frontend](docs/src/manuals/bloodbank-frontend.md)
and [Docker Compose](docs/src/manuals/compose-deployment.md) manuals for implementation and run guidance.

## Development

For source builds and manual development, see the [development workflow](docs/src/development-workflow.md)
and repository-wide [agent/project rules](AGENTS.md). Local scripts remain
available for backend/frontend development; the Docker Compose path above is the
recommended way to run the complete application.

## Tools

The normal runtime requires only Docker Desktop (or a compatible Docker Compose
engine) and Git. A GitHub classic token with `read:packages` is required only to
build the image. For source-level testing and SQL checks, install JDK 25,
Node.js/npm, Python 3 and Docker/Testcontainers.

No local `psql` is required. The Compose deployment manual describes runtime
setup and how to provide the temporary package-read token.

Create a classic token with `read:packages` at
[GitHub token settings](https://github.com/settings/tokens/new?description=ITE4120+Helex+packages+read-only&scopes=read:packages).
Follow the [Compose deployment manual](docs/src/manuals/compose-deployment.md)
to pass it as a temporary build secret. Never commit the token.
