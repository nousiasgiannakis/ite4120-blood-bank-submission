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

### First-time setup (Windows)

1. Install Git and Docker Desktop. Start Docker Desktop and wait for it to be running.
2. Clone this repository and open PowerShell in the repository root (the folder containing `.env.example` and `README.md`).
3. Create a [GitHub classic personal access token](https://github.com/settings/tokens/new?description=ITE4120+Helex+packages+read-only&scopes=read:packages) with the `read:packages` scope. The GitHub account must also have access to the private Helex packages. This token is needed to build the app, not to sign in to it.
4. Create your own settings file and open it:

   ```powershell
   Copy-Item .env.example .env
   notepad .env
   ```

   Replace the placeholders with your GitHub username and token, then save the file. Do not put real credentials in `.env.example` or commit them. `.env` is ignored by Git. If `.env` already exists, edit it instead of overwriting it.
5. From the repository root, run:

   ```powershell
   Remove-Item Env:GITHUB_ACTOR, Env:GITHUB_TOKEN -ErrorAction SilentlyContinue
   docker compose --env-file .env -f .\docker\compose.yaml up --build -d
   ```

   The first build downloads dependencies and may take several minutes. The first command removes old credentials from this PowerShell session so they cannot override `.env`; it does not delete the file. Wait for the build to finish successfully before opening the app.
6. Open <http://localhost:18440/bloodbank/operations>. Local Docker setup uses mock authentication; you do not need to configure Keycloak or OIDC.

### Later use and troubleshooting

- To start the already built app, run `docker compose --env-file .env -f .\docker\compose.yaml up -d` from the repository root. To stop it without deleting data, run `docker compose --env-file .env -f .\docker\compose.yaml down`.
- If the build reports `401 Unauthorized`, check that the token is valid and unexpired, is a **classic** token with `read:packages`, and that its account can access the packages. Save the corrected token in `.env`, then repeat step 5. A failed build does not update an older image.
- If the browser says **Authentication is not configured**, rebuild successfully using step 5 and refresh the page with `Ctrl+F5`. An older image or cached page can lack the mock-auth configuration.
- If startup fails, check `docker compose --env-file .env -f .\docker\compose.yaml ps` and `docker compose --env-file .env -f .\docker\compose.yaml logs application`.

The Compose stack runs the application UI/API in one container and PostgreSQL
in another. Data persists when the containers are stopped. Adding `-v` to the
`down` command permanently deletes the database and settings volumes.

| What | Where |
| --- | --- |
| Blood Bank UI | http://localhost:18440/bloodbank/operations |
| Inventory | http://localhost:18440/bloodbank/units |
| Donations and fictional donors | http://localhost:18440/bloodbank/donations · `/bloodbank/donors` |
| Blood Bank-only Swagger UI | http://localhost:18440/swagger-ui.html |
| Health | http://localhost:18440/actuator/health |
| PostgreSQL (local development) | localhost:18520 · `scripts/psql` |
| Documentation book (optional) | `scripts/run-docs` → http://localhost:18740 |

A fresh local deployment includes a small fictional demonstration fixture.
See the [presentation guide](docs/src/manuals/bloodbank-presentation.md) for
walkthroughs and expected outcomes. In Settings, the red reset button explicitly
replaces **all** Blood Bank records and histories, including records you entered,
with the fixture. This cannot be undone. It retains the simulated date and other
settings, but sets the shelf life to 40 days.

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
