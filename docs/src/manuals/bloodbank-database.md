# Blood Bank database and migrations

PostgreSQL stores the fictional Blood Bank records. Docker Compose keeps the database in the named `pgdata` volume; the application runs Liquibase on startup. Never create or alter application tables by hand.

## Main data

The `bloodbank` schema contains blood types and four surgery rooms, donors, donation attempts, blood units, planned operations, unit allocations, and append-only unit events. A blood unit retains its identifier throughout allocation, transfusion, quarantine, expiry, discard and restoration. Platform `core` objects supply IDs and system audit columns.

The master changelog is configured in `backend/src/main/resources/application.yml`; the Blood Bank's append-only changesets are under `backend/src/main/resources/bloodbank/db/changelog/bloodbank/`. New changes append a numbered changeset and an include; never edit a changeset already applied to a database. Run `scripts/check-changesets.ps1` before changing SQL.

The local demo context seeds fictional data relative to the database date. It includes recent donation attempts and two old attempts whose donors have zero cooldown remaining, along with units and operation lifecycle examples.

## Data persistence and reset

`docker compose -f docker/compose.yaml down` stops services and preserves the `pgdata` volume. `docker compose -f docker/compose.yaml down -v` deletes the database and app configuration volumes. This is destructive and appropriate only when the local demo data/settings can be discarded; Liquibase recreates the schema and fixtures at the next start.

Automated backend integration tests use a fresh Testcontainers PostgreSQL database, apply the full changelog and then run the business tests.
