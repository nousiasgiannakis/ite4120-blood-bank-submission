# Manual · Run the Blood Bank with Docker

The React application and Spring Boot API run together in one container; PostgreSQL runs in another with persistent storage. The host needs Docker Desktop (or a compatible Docker Compose engine), Git and network access. Java, Gradle and Node are installed only inside the image build stages.

## First run on Windows

1. Install and start Docker Desktop; wait for its engine to be running.
2. Clone this repository and open PowerShell in its root directory.
3. Create a GitHub **classic** personal access token with `read:packages` access to the ITE4120 package mirror. Use an account that can read the mirrored packages. The token is needed only while building because the application uses published Helex packages. Compose mounts it as a temporary BuildKit secret; it is not included in the image or runtime container.
4. Follow the first-time setup in the repository README to create the ignored root `.env` file and start the stack. Do not store credentials in `.env.example`.

The first build downloads dependencies and may take several minutes. Later runs reuse the image. Shell environment variables override `.env`, so clear old `GITHUB_ACTOR` and `GITHUB_TOKEN` variables as shown in the README before rebuilding.

## Open and stop the app

- Operations: <http://localhost:18440/bloodbank/operations>
- Inventory: <http://localhost:18440/bloodbank/units>
- Swagger (Blood Bank endpoints only): <http://localhost:18440/swagger-ui.html>
- Health: <http://localhost:18440/actuator/health>

Stop containers while preserving data with `docker compose -f .\docker\compose.yaml down`. To delete the database and local presenter settings as well (irreversible), use `docker compose -f .\docker\compose.yaml down -v`.

## Other computers and ports

Repeat first-run setup on each computer; its containers and database volumes are local. If port 18440 or 18520 is already occupied, set a free port before starting, for example:

```powershell
$env:APP_PORT = '18450'
$env:ANIMALS_PG_PORT = '18530'
```

The application then opens at `http://localhost:18450`. Do not publish the fictional local mock-auth setup as a production service.

## Troubleshooting

- **401 while building:** check that the token is valid, unexpired, a classic token with `read:packages`, and that the account can read the mirrored package repository. Clear any old shell credentials as shown in the README. A failed build does not update an older image.
- **Authentication is not configured:** rebuild successfully using the README instructions, then hard-refresh the browser with `Ctrl+F5`. The local Compose configuration uses mock authentication, not OIDC.
- **App stays unhealthy:** inspect `docker compose -f .\docker\compose.yaml logs application` and `... logs postgres` for startup or Liquibase errors.
- **Port already in use:** set `APP_PORT` (app) or `ANIMALS_PG_PORT` (PostgreSQL) before starting.
- **Reset demo data:** `docker compose -f .\docker\compose.yaml down -v` deletes persistent data; then run the first-start command again to rebuild and reseed.
