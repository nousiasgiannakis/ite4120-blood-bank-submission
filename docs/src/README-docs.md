# Blood Bank project documentation

This book describes the fictional, local Blood Bank application. The confirmed
specification is the source of truth for behavior; its business and system
acceptance tests are linked in the specification. The user story describes the
primary staff roles.

| Topic | Document |
| --- | --- |
| Goals and acceptance criteria | [Blood Bank user story](user-stories/BLOOD-US-001.md) |
| Behavior and executable business-test cases | [Blood Bank specification](specifications/BLOOD.01-blood-bank.md) |
| Local deployment | [Docker Compose manual](manuals/compose-deployment.md) |
| API contract | [Blood Bank API manual](manuals/bloodbank-api.md) |
| Database and UI | [Database](manuals/bloodbank-database.md) · [Frontend](manuals/bloodbank-frontend.md) |

## Run and inspect

Start the full stack from the repository root with
`docker compose -f docker/compose.yaml up --build -d` (see the [Compose manual](manuals/compose-deployment.md)).

| Service | URL |
| --- | --- |
| Blood Bank UI | <http://localhost:18440/bloodbank/operations> |
| Blood Bank-only Swagger UI | <http://localhost:18440/swagger-ui.html> |
| Blood Bank OpenAPI JSON | <http://localhost:18440/v3/api-docs> |
| Health | <http://localhost:18440/actuator/health> |
| Documentation book | <http://localhost:18740> — `scripts/run-docs` |

Swagger UI is generated from the running code by springdoc, so it is always
current — the same generated-never-drawn principle as the ER diagram. Endpoints
answer only with `Authorization: Bearer <user>`; the *Authorize* button in
Swagger UI takes any username in local mode.

Swagger is generated from the running backend and filtered to `/api/bloodbank/**`.
The local mock-auth setup is for fictional demonstrations, not production.
