# Blood Bank database and migrations

PostgreSQL stores the fictional Blood Bank records. Docker Compose keeps the database in the named `pgdata` volume; the application runs Liquibase on startup. Never create or alter application tables by hand.

## Main data

The `bloodbank` schema contains blood types and four surgery rooms, donors, donation attempts, blood units, planned operations, unit allocations, and append-only unit events. A blood unit retains its identifier throughout allocation, transfusion, quarantine, expiry, discard and restoration. Platform `core` objects supply IDs and system audit columns. External last-donation dates are retained separately from local donation records. Voiding hides an eligible erroneous donation and unit from ordinary lists without hard-deleting their history.

The master changelog is configured in `backend/src/main/resources/application.yml`; the Blood Bank's append-only changesets are under `backend/src/main/resources/bloodbank/db/changelog/bloodbank/`. New changes append a numbered changeset and an include; never edit a changeset already applied to a database. Run `scripts/check-changesets.ps1` before changing SQL.

A fresh local deployment creates a minimal fictional demonstration set relative to the configured simulated date. Existing deployments retain their records until the user explicitly confirms a reset. Settings now live in the database; an existing local settings JSON file is imported once during upgrade, after which the database is authoritative.

The local-only reset action atomically deletes all Blood Bank business records and histories, including user-entered records, and replaces them with the demo fixture. It preserves reference tables, other schemas, simulated date and other settings, but sets shelf life to 40 days. This deletion cannot be undone. See the presentation guide for the fixture and steps.

## Data persistence and reset

`docker compose -f docker/compose.yaml down` stops services and preserves the `pgdata` volume. `docker compose -f docker/compose.yaml down -v` deletes the database and app configuration volumes. This is destructive and appropriate only when the local demo data/settings can be discarded; Liquibase recreates the schema and fixtures at the next start.

Automated backend integration tests use a fresh Testcontainers PostgreSQL database, apply the full changelog and then run the business tests.
