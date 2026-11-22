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
| User story and specifications | [User story](docs/src/user-stories/BLOOD-US-001.md), [main specification](docs/src/specifications/BLOOD.01-blood-bank.md), [presentation reset](docs/src/specifications/BLOOD.02-presentation-reset-draft.md), [course alignment](docs/src/specifications/BLOOD.03-course-alignment-draft.md) |
| Individual work diary and detailed project history | [PROJECT_LOG.md](PROJECT_LOG.md) |
| Database migrations | `backend/src/main/resources/bloodbank/db/changelog/` |
| API and business rules | `backend/src/main/java/ee/taltech/ite4120/bloodbank/` · [API manual](docs/src/manuals/bloodbank-api.md) |
| Automated business and integration tests | `backend/src/test/java/ee/taltech/ite4120/bloodbank/` |
| UI and API client | `frontend/src/pages/bloodbank/` · `frontend/src/api-bloodbank.ts` |
| Presentation walkthrough | [Blood Bank presentation guide](docs/src/manuals/bloodbank-presentation.md) |
| Local container stack | `docker/compose.yaml` + `docker/Dockerfile` |

## Notes for the reviewer

The project is a solo, AI-assisted extension of the Animals course template;
the diary describes the student's decisions, estimated time and agent-assisted
work. Start with the guide above to demonstrate the fictional workflows. The
local central-authority confirmation makes an HTTP request to an in-app mock,
and the result is shown in Operations. The separate forge-xroad adapter is a
teaching skeleton, not a tested live X-Road service: it requires an actual
security server and service contract. Do not treat the mock as real stock or the
application as a clinical system.

Local mode uses mock authentication and a destructive demonstration reset.
Compose publishes application and database ports on host interfaces by default;
use only on a trusted local machine/network, do not expose it to the internet,
and use fictional data only. The reset confirmation deletes all Blood Bank
records and histories in that installation.

## Run the application

### First-time setup (Windows)

1. Install Git and Docker Desktop. Start Docker Desktop and wait for it to be running.
2. Clone this repository and select the `submission/blood-bank` branch. For example, in PowerShell:

   ```powershell
   git clone --branch submission/blood-bank https://github.com/nousiasgiannakis/ite4120-blood-bank-submission.git
   cd ite4120-blood-bank-submission
   ```

   For an existing clone, select that branch and pull it. Open PowerShell in the repository root (the folder containing `.env.example` and `README.md`). A private repository must first be shared with the reviewer's GitHub account.
3. Each reviewer uses their own [GitHub classic personal access token](https://github.com/settings/tokens/new?description=ITE4120+Helex+packages+read-only&scopes=read:packages) with the `read:packages` scope. The account must be able to read the course's Maven package mirror at `igorboss/ite4120`; repository access and package access are separate. The lecturer's template describes its npm packages as public, though GitHub still requires a token for npm. This token is needed to build the app, not to sign in to it. Do not share someone else's token.
4. Create your own settings file and open it:

   ```powershell
   Copy-Item .env.example .env
   notepad .env
   ```

   Replace the placeholders with your GitHub username and token, then save the file. Do not put real credentials in `.env.example` or commit them. `.env` is ignored by Git. If `.env` already exists, edit it instead of overwriting it. If using a graphical editor instead, save a separate file named exactly `.env` and leave `.env.example` unchanged.
5. From the repository root, run:

   ```powershell
   Remove-Item Env:GITHUB_ACTOR, Env:GITHUB_TOKEN -ErrorAction SilentlyContinue
   docker compose --env-file .env -f .\docker\compose.yaml up --build -d
   ```

   The first build downloads dependencies and may take several minutes. The first command removes old credentials from this PowerShell session so they cannot override `.env`; it does not delete the file. Wait for the build to finish successfully before opening the app.
6. Open <http://localhost:18440/bloodbank/operations>. Local Docker setup uses mock authentication; you do not need to configure Keycloak or OIDC.

### Later use and troubleshooting

- To start the already built app, run `docker compose --env-file .env -f .\docker\compose.yaml up -d` from the repository root. To stop it without deleting data, run `docker compose --env-file .env -f .\docker\compose.yaml down`.
- If the build reports `401 Unauthorized` or `403 Forbidden`, check that the token is valid and unexpired, is a **classic** token with `read:packages`, and that its account can access the course package mirror. Ask the lecturer about course-repository access if necessary. Save the corrected token in `.env`, then repeat step 5. A failed build does not update an older image.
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

Local mode signs in automatically as a mock user. The database and settings
persist in Docker volumes when containers are stopped. Removing those volumes
permanently deletes their data.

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
