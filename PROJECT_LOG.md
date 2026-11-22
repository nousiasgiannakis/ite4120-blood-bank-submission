# Project and Testing Log

## Purpose

This file records what we discover and test while learning this project. It will
also record commands, results, errors, screenshots or observations, and the
conclusion of each step.

## 2026-11-20 - Initial project review

### What the project is

This is an ITE4120 course application for an animal register. It currently
contains the example implementation of an animals component.

The application has three main parts:

1. **Frontend:** React and TypeScript. It shows animal lists and animal details
   in a browser.
2. **Backend:** Java and Spring Boot. It provides the REST API and business rules.
3. **Database:** PostgreSQL and Liquibase. It stores animals, species and
   vaccination records.

### What is already implemented

- The browser opens at `/animals`.
- The animal list can search and filter animals.
- A record page allows viewing, editing and retiring an animal.
- The backend has an API for listing, creating, reading, updating and retiring
  animals.
- The owner personal code is looked up through a mock population-registry
  adapter. The animal remains usable if that registry is unavailable.
- The database is created from Liquibase changesets.
- Two executable business tests cover:
  - refusing a future birth date;
  - preventing duplicate active registry codes and allowing reuse after
    retirement.

### Main locations

| Area | Location |
|---|---|
| Beginner instructions | `README.md` |
| Repository rules | `AGENTS.md` |
| Animal specification | `docs/src/specifications/ANIMALS.01-animal-register.md` |
| Backend application | `backend/src/main/java/ee/taltech/ite4120/` |
| Animal REST controller | `backend/src/main/java/ee/taltech/ite4120/animals/api/AnimalController.java` |
| Animal business service | `backend/src/main/java/ee/taltech/ite4120/animals/service/AnimalService.java` |
| Animal database changesets | `backend/src/main/resources/animals/db/changelog/animals/` |
| Backend tests | `backend/src/test/java/ee/taltech/ite4120/animals/AnimalBusinessRulesIT.java` |
| Frontend pages | `frontend/src/pages/` |
| Frontend API calls | `frontend/src/api.ts` |

### Important technical note

This repository is a **template**. It contains a worked animal-register example,
but it does not yet contain the student's own new component. Before a new
component is implemented, it should first have a written specification and
business tests.

### Current test stage

No application has been started and no test suite has been run during this
initial review.

### 2026-11-20 - Environment check

| Tool | Result |
|---|---|
| Java | OpenJDK 25.0.4.1 found |
| Node.js | 24.21.0 found |
| npm | 11.19.0 found |
| Docker | 29.8.2 found |
| Docker engine | Not currently running or not reachable |
| Python | 3.14.8 found |
| Git | 2.56.1 found at `C:\Program Files\Git\cmd\git.exe` |

Git was not included in the current PowerShell PATH, but it is installed.
The direct Git check showed that the repository is currently on `main`, tracking
`origin/main`. No implementation work should be committed on `main`.

The worktree has the expected source files plus many existing `desktop.ini`
untracked files and `.vs/`. These appear to be Windows/editor metadata. They
are unrelated to the application and will not be changed or deleted.

The project log itself is the only new file created during this review.

Docker CLI is installed, but the Docker engine was not running. The standard
Docker Desktop executable path was not present, and Windows search could only
identify the Docker Desktop settings application. Docker Desktop therefore
needs to be started manually by the user before backend and Testcontainers
tests can run.

### 2026-11-20 - Docker engine running

The Docker engine is now running.

Before starting the project infrastructure, Docker showed:

- `ite4120-postgres-1`: the project PostgreSQL container, previously stopped
- `angry_payne`: an unrelated Ubuntu container from earlier experiments
- `quirky_gagarin`: an unrelated hello-world container from earlier experiments

The unrelated containers were left untouched.

The project database was started with the repository compose file without
removing its existing Docker volume:

```powershell
docker compose -f ".\docker\compose.yaml" up -d
```

The project PostgreSQL container is healthy and listening on host port 18520.
No database reset or deletion was performed, so data from earlier project work
may still exist in the local database.

This matters for manual testing: old data could affect searches or tests that
expect an empty or known database. Automated business tests use a separate
throwaway PostgreSQL database and are not affected by this local volume.

### 2026-11-20 - Clean Docker slate

The local Docker state was reset as requested:

```powershell
docker compose -f ".\docker\compose.yaml" down -v
docker rm angry_payne quirky_gagarin
docker compose -f ".\docker\compose.yaml" up -d
```

Results:

- The `ite4120_pgdata` volume was deleted and recreated.
- The earlier `angry_payne` and `quirky_gagarin` containers were removed.
- The project database container `ite4120-postgres-1` was recreated.
- PostgreSQL is healthy on host port 18520.
- Docker now contains only the project PostgreSQL container.

This gives a clean local project database. Liquibase will create the schema
again when the backend starts.

### 2026-11-20 - Existing backend tests

Command:

```powershell
cd backend
.\gradlew.bat test --console=plain
```

Result: **BUILD SUCCESSFUL** in 36 seconds.

The test report contains five tests across three classes:

- 2 animal business rules, no failures
- 1 X-Road adapter skeleton test, no failures
- 2 write-attribution tests, no failures

This confirms that:

- the Java code compiles;
- the Spring application context starts;
- Liquibase can create the database schema in throwaway PostgreSQL containers;
- the two animal business rules pass;
- the X-Road skeleton behaves as tested;
- database row metadata records the signed-in or application author.

### 2026-11-20 - Frontend dependency and type check

Command:

```powershell
cd frontend
npm ci
npx tsc -b
```

Result:

- `npm ci` installed 225 packages successfully.
- `npx tsc -b` passed with no TypeScript errors.
- npm reported 4 dependency advisories: 1 moderate and 3 high.
- No package versions or dependency manifests were changed automatically.

The advisory count is useful follow-up information, but package upgrades should
not be attempted until we understand whether they affect a class deliverable or
whether repository-maintained dependencies need coordinated updates.

### 2026-11-20 - Application startup smoke test

The backend and frontend were started with the repository scripts.

Backend:

- Port: `18440`
- Spring health endpoint: HTTP 200
- Swagger UI: `http://localhost:18440/swagger-ui.html`
- Mock-authenticated species request: HTTP 200
- Species returned: CAT, DOG, HORSE, and PARROT

Frontend:

- Port: `18640`
- Animals route: HTTP 200
- Browser address: `http://localhost:18640/animals`

The backend's local profile enables mock authentication and the mock owner
registry. The project is therefore ready for manual browser testing.

### 2026-11-20 - Manual browser test: owner and registry code

The user registered an animal through the browser and observed:

- The same owner can be used for more than one animal.
- A registry code already used by another active animal cannot be reused.

These observations match the specification: owner personal codes are not
required to be unique, while registry codes must be unique among active
animals. The automated test also verifies that a registry code becomes
available again after the first animal is retired.

### 2026-11-20 - Manual browser test: editing an animal

The user edited an animal and observed that its registry code cannot be changed.
This is intentional and matches the specification: the registry code is
immutable after registration. To use a different code, retire the animal and
register it again with the desired code.

### 2026-11-20 - Manual browser test: duplicate animal details

The user registered another animal with the same characteristics as an existing
animal but with a different registry code. The application accepted it. This
matches the specification: active registry codes must be unique, but the other
animal characteristics do not have a uniqueness rule.

### 2026-11-20 - Manual browser test: retire an animal

The user retired an animal through the browser. The specification defines
retirement as a soft delete: the animal should no longer appear among active
animals, while its record remains in the database with retired status.

The user then registered a new animal using the retired animal's previous
registry code. The registration succeeded, confirming that retirement releases
the code for reuse.

### Next step

Learn how the Swagger page represents the backend API, then use read-only
operations to explore it. The user would also like a beginner-friendly outline
of the expected course project before choosing or developing their own component.

### 2026-11-20 - Swagger authentication

The user tried a `GET` request in Swagger and received HTTP 401. In plain
language, 401 means the API did not receive acceptable sign-in information.
This project requires an `Authorization: Bearer <username>` header for business
API routes.

In the local mock-auth profile, the username can be any non-empty name. Swagger
UI provides an **Authorize** button that adds the header to later requests.
This is mock development sign-in, not a real password or production login.

### 2026-11-20 - Finding an animal ID

The user received HTTP 404 while trying an animal-by-ID request in Swagger. The
frontend does not display the database ID as a table column; it is available in
the animal detail page URL after `/animals/`, or in the `id` property returned
by `GET /api/animals`. The ID is distinct from the visible registry code.

The user successfully found an animal using its ID, and wants to learn how to
create an animal by sending JSON through Swagger instead of using the website.

The user successfully registered an animal through Swagger JSON, retired it,
and registered it again with a changed registry code. They observed that the
code's format did not need to follow a special pattern; this matches the
specification, which requires a non-blank code of at most 50 characters that is
unique among active animals.

The user asked why the animal has both a system-generated ID and a
user-entered registry code. We discussed the distinction: the ID is an internal
technical identifier assigned by the database, while the registry code is a
required business-facing identifier and is unique among active animals.

The user asked whether internal IDs can be reused. In normal operation they are
generated from a database sequence and are not recycled when an animal is
retired; the retired record retains its ID. Registry codes, by contrast, may be
reused after retirement.

The user asked where retired records can be viewed and whether records can be
permanently deleted. The current UI and API list only active animals; retired
rows remain in the database with retired status, but there is no retired-record
screen, restore endpoint, or hard-delete endpoint. The project follows a
soft-delete convention to preserve records and audit history.

The user wants to understand the owner-registry adapter and whether their class
project should work with X-Road. The current template defaults to a local HTTP
mock; its X-Road adapter is a teaching skeleton with stand-in service details,
not a live connection. A real integration requires the provider's actual X-Road
service contract and security-server configuration.

The user asked why a PUT request body omits the ID while the response contains
it and includes additional fields. The ID is supplied in the URL path; the
response describes the complete saved record and includes server-generated
identity and `sys*` audit metadata. The update request still requires the
registryCode field, but the service preserves the stored code. PUT should be
treated as a full update: omitted optional fields are set to null, so values to
keep should be included.

The user questioned why PUT requires `registryCode` when the URL ID identifies
the record and the service ignores registry-code changes. This is a contract
design awkwardness: create and update currently share `AnimalRequest`, where
registryCode is required. A clearer design would use separate create and update
request shapes, with registryCode present for creation but omitted from updates.

### 2026-11-20 - Swagger delete attempt: backend unavailable

The user attempted a DELETE request in Swagger. The page reported “Failed to
fetch,” and its browser events showed the connection was refused. A read-only
check of the backend health endpoint at `http://localhost:18440/actuator/health`
also could not connect. The DELETE result is therefore unconfirmed; do not
assume the animal was retired. Restart the backend before retrying and verify
the animal's status afterward. A restart was attempted but blocked because
service-change approval was unavailable; no service or database changes were
made.

The user restarted the backend independently and retried the DELETE request.
Swagger returned HTTP 204, the expected success response for retirement
(successful response with no body). The previous failed attempt was caused by
the backend being unavailable; the retry succeeded.

The user asked whether Swagger's GET search can return animals grouped by
owner. The current GET list supports pagination, sorting, text search and
species filtering only; it does not group by owner or filter by owner code.
Owner details are looked up separately for one animal at a time.

The user explored `GET /api/animals/species` and noticed that each species has
a machine-readable `code` (for example `CAT`) and a human-readable `name` (for
example `Cat`). Animal records store and send the code; the reference list
provides the display name. Only codes present in the species reference list are
accepted.

The user successfully looked up an animal's owner using internal ID 1007.
This confirms owner lookup for that record, but does not establish that retired
animals remain accessible: the owner endpoint first requires the animal to be
active. Registry-code reuse does not affect the lookup because the endpoint
identifies the animal by internal ID and then looks up the owner code stored on
that animal.

The user asked about the Swagger mock-owner-registry endpoint. It looks up a
person by personal code in a small set of canned mock records and returns
person details only; it does not search for or return animals. The separate
animal-owner endpoint starts with an active animal ID, reads that animal's
owner code, and then calls the registry adapter.

The user asked about `MockUmaController`. It provides mock authentication
support for the frontend: one endpoint lists sample mock users, and another
reports the current mock user and privileges. It is local development plumbing,
not an animal/owner data feature or real login system.

### 2026-11-20 - Preparing to plan the student's component

The user wants a beginner-friendly explanation of what to build and guidance
on whether to start a fresh repository. The current workspace is already on
branch `main` tracking GitHub `origin/main` (repository name `ite4120`), so it
appears to be connected to an existing GitHub repo. The GitHub CLI is not
installed, and the available GitHub integration does not provide repository
creation. Recommended direction: keep the course template rather than start
from an empty repo; develop locally on a feature branch and use the existing
GitHub repo as the remote unless course instructions say to fork/create a
different classroom repo.

The user supplied `https://github.com/nousiasgiannakis/blood-flow.git` as the
new project remote. It already contains an initial `main` commit with `.gitignore`,
`LICENSE`, `Notes`, and a brief `README.md`; it is not empty. A separate local
clone was created at `C:\Users\nousi\My Drive\TalTech\IT technologies\blood-flow`
and a working branch `project/blood-flow` was created. Its `origin` points to
the supplied GitHub URL. No files were pushed or overwritten. The existing
`Project_Pets` checkout remains untouched.

The user wants to understand Swagger schemas and how to plan the data shapes
needed by their own UI. The live OpenAPI document lists `AnimalRequest`,
`Animal`, `AnimalQueryParams`, `QueryResultAnimal`, `SearchResultMeta`,
`Species`, `OwnerInfo`, and `RrPersonResponse`. These serve different purposes:
write input, saved-record output, search parameters, paginated-list wrapper,
pagination metadata, reference options, normalized owner output, and mock
registry wire data, respectively.

### 2026-11-20 - Direction reset for the next project

The user has chosen to continue in the original local `Project_Pets` repository
and to disregard the earlier alternative project/repository plans. Do not move
or recreate this repository, and do not assume any project domain. The user
wants to open this folder in Visual Studio and begin a new course component
after defining its requirements.

Created [`NEXT_AGENT.md`](./NEXT_AGENT.md) with a concise handoff for the next
agent. The next project step is to review the class assignment with the user,
draft a specification, and stop for confirmation before writing business tests
or implementation code.

### Current session - Repository and specification review

Reviewed `AGENTS.md`, `.github/copilot-instructions.md`, the animals user story
and specification, and `README.md`. Confirmed that the animals register is the
worked example and that the intended course deliverable is a new domain
component with a written specification and business tests before implementation.

No implementation, tests, or project configuration were changed during this
review. The next action remains to review the class assignment and define the
new component's requirements with the user.

### Current session - Blood-bank project planning

The user chose a blood-bank domain for the new component and wants to build it
inside this repository as a finished course deliverable, with beginner-friendly
step-by-step guidance. The planned process is requirements first, then a user
story and specification, then business tests, and only afterward implementation.

The assignment brief and exact blood-bank scope have not yet been provided. Until
the user confirms otherwise, planning will use these provisional boundaries:

- fictional or anonymized data only;
- blood-bank staff as the primary user;
- an initial focus on donations, inventory, and hospital requests;
- no live X-Road or external registry integration;
- the animals component remains an architectural example and is not rewritten.

These are assumptions for discussion, not confirmed requirements.

### 2026-11-21 - Assessment criteria and blood-bank specification draft

Read `ASSESSMENT-CRITERIA-en-2026.pdf`. The pass/fail course deliverable requires:

- one component different from the animals example;
- a specification matching the built solution;
- at least three tables and at least one foreign key;
- one create and one reporting API operation, validation and a consistent error model;
- at least one X-Road-style service call against a test or mock environment;
- at least one UI view using the course component library;
- at least two executable business tests;
- a defence and work diary.

The user confirmed the intended scope:

- primary roles are donation employees, doctors scheduling operations, and central blood-bank staff;
- donors do not need to be a primary application user;
- all data is fictional or anonymized;
- the system is local only and uses no live external registry;
- the X-Road requirement will be demonstrated through a local/mock adapter, not a real service.

Created `feature/blood-bank-spec` and drafted:

- `docs/src/user-stories/BLOOD-US-001.md`;
- `docs/src/specifications/BLOOD.01-blood-bank.md`.

The draft includes seven business tables conceptually, unit and operation lifecycle rules, blood compatibility, a mock X-Road confirmation, UI views and seven proposed business tests. No implementation or executable tests have been added yet.

Next decision: confirm or revise the drafted specification. Implementation must wait until the specification is confirmed, as required by `AGENTS.md`.

### 2026-11-21 - Donation corrections and test clarification

Expanded the blood-bank draft based on the user's request:

- Past donations may be edited for date, volume and result.
- The donor and donation identity remain immutable.
- Changing an accepted donation to rejected is allowed only while the linked unit is available and unallocated.
- In-use units cannot be reversed from accepted to rejected.
- Changing rejected to accepted creates a unit, while date/volume corrections keep the existing unit and history.
- Clarified business test 5: a unit must first be allocated/reserved for the specific operation before transfusion.
- Added donation-correction business tests 8 and 9, for a total of nine specified test cases.

The specification is now `Confirmed` after the user's explicit confirmation.

### 2026-11-21 - Nine blood-bank business tests prepared

Created `BloodBankBusinessRulesIT` with executable coverage for all nine specified business rules:

1. rejected donation creates no unit;
2. accepted donation creates one available unit and handling events;
3. incompatible unit is refused;
4. unit cannot be allocated twice;
5. transfusion requires reservation for the selected operation;
6. event history is append-only and chronological;
7. central-authority mock failure leaves local allocation unchanged;
8. past donation date and volume can be corrected;
9. accepted donation cannot be rejected after the unit is reserved.

Test-first run was red because the blood-bank model, service and adapter classes did not exist. The core implementation and seven-table Liquibase migration set were then added. A compile verification using an isolated alternate Gradle build directory passed for both production and test Java.

The runtime test suite could not start because Docker Desktop's Linux engine was unavailable on this machine. Testcontainers therefore could not create the throwaway PostgreSQL database. Docker is not running in this environment, and no Docker reset or destructive database action was performed.

### 2026-11-21 - Docker available: all blood-bank business tests pass

Docker Desktop's Linux engine is now reachable (Docker server 29.9.3). The isolated Testcontainers run applied the full Liquibase schema and executed `BloodBankBusinessRulesIT` against a throwaway PostgreSQL container.

Result: 9 tests, 0 failures, 0 errors, 0 skipped.

Two test failures found during the first Docker run were corrected:

- duplicate allocation now checks active allocation before generic unit availability, so the second allocation answers `unit already allocated`;
- the append-only event test compares stable event IDs rather than object identity.

Temporary alternate Gradle build directories were removed after verification. No database reset or destructive database action was performed.

### 2026-11-21 - Blood-bank demo UI, API and fictional data

Implemented the basic local demo surfaces:

- REST API routes for donors, donations and corrections, inventory and event history, operations, unit allocation, transfusion, and central mock confirmation.
- Browser views under `/bloodbank/units`, `/bloodbank/operations`, `/bloodbank/donations`, and `/bloodbank/donors`, using Ant Design controls and tables.
- A local mock central-authority adapter and RFC problem response with HTTP 502 on its failure.
- A demo-context seed changeset with fictional donors, donations, inventory, two operations, one reservation and unit handling history.

Verification:

- Full backend Gradle test suite passed against Testcontainers.
- Frontend `npx tsc -b` passed and `npm run build` succeeded.
- `scripts/check-changesets.ps1` passed (15 changelogs scanned).
- Local database is healthy; Liquibase applied the new blood-bank schema and demo rows.
- Backend health and Swagger returned HTTP 200; Swagger lists 10 blood-bank paths.
- Browser page `/bloodbank/units` and its proxied API returned HTTP 200.
- Demo API lists return 4 fictional donors, 4 donations, 3 units and 2 operations.

The local backend and frontend development servers are currently running at `http://localhost:18440` and `http://localhost:18640`. The user can open `http://localhost:18640/bloodbank/units` for inventory or `http://localhost:18440/swagger-ui.html` for the API.

### 2026-11-21 - User-proposed blood-bank changes (original proposal list)

The following ideas were proposed by the user. They are recorded as the user's own proposals, not as agent-generated requirements or accepted design decisions. When first recorded, the user asked for critique and discussion before applying them to the model; the acceptance status is recorded in the later implementation entry below.

1. Define a standard blood-unit expiry date, either entered during donation recording or calculated automatically after a standard number of days.
2. Set the normal collected-volume range to 400–550 mL. Record a donation below 400 mL, immediately discard its blood unit (if one would otherwise be made), and place the donor in a 90-day cooldown.
3. Allow staff to mark a donation/unit disqualified before expiry when an inventory-condition problem makes it unusable. If it is assigned to a future operation, offer a compatible available replacement or warn that the operation has a unit shortfall.
4. Allow staff to correct an accidental discard classification. If the unit has not expired, restore it to availability while preserving its original identifier and recording the correction and handling history.
5. After an operation that required/was allocated five units uses only three, return the two unused units to availability if they have not expired, preserving each unit identifier and recording its history.
6. When staff enter another donation for a donor with a donation in the preceding 90 days, show the prior record and ask whether this is a correction to the prior donation or a genuinely new donation.
7. Evaluate whether the mock X-Road feature is useful; remove it if it serves no meaningful demonstration purpose.
8. Remove the `DEMO` prefix from codes and add more fictional records in each category.
9. Display each unit's expiry date in inventory.
10. Identify donors using their Estonian personal identity code; allow their names to change, keep that code immutable, and link their donations to the donor record.
11. For presentations, provide a way to move simulated time forward so the user can demonstrate operations, changing inventory state and units expiring. The user also asked whether current data can be altered dynamically for this demonstration.

At the time this list was drafted, its proposals had not yet been reviewed. The personal identity-code proposal is still unresolved and will not be implemented using real identifiers; the project scope remains fictional data only. The mock central-authority adapter is retained for demonstration and does not represent a live X-Road connection.

### 2026-11-21 - User-confirmed blood-bank policies and test-first implementation

The user reviewed the proposal list and confirmed the following policies. These remain the user's proposals and choices; the implementation is not being attributed to the agent:

- Use a configurable 42-day default unit shelf life, 400 mL minimum, 550 mL maximum, 90-day low-volume cooldown, and 90-day recent-donation warning.
- Record any below-minimum positive collection as `LOW_VOLUME`, create a non-allocatable discarded unit record, and apply cooldown. Reject volume above the configured maximum.
- Show a duplicate-donation warning and let staff choose correction or a new donation; the warning alone does not block entry.
- Distinguish quarantine, pending disposal (`TO_BE_DISCARDED`) and confirmed disposal (`DISCARDED`). Restore only quarantined or pending-disposal records that have not expired; keep identifiers and append events.
- At operation closeout, mark reported transfusions and return unused, unexpired reservations with their original unit codes.
- Keep the mock X-Road demonstration and add a presenter-controlled simulated date, independent of the computer clock.
- Remove the `DEMO-` prefix from fictional business codes and add more fictional demo records.
- Keep donor data fictional. The proposed use of Estonian personal identity codes remains deferred; no real or syntactically valid personal identifiers will be added.

Updated the confirmed specification and user story before coding. Expanded `BloodBankBusinessRulesIT` from nine to sixteen business cases before implementing the added rules. Added a local JSON settings store at `backend/config/bloodbank-local-config.json` (tests use the OS temporary directory), settings and clock endpoints, donation rules, expiry processing, unit lifecycle actions, operation closeout, and browser controls. Appended two Liquibase changesets; released changesets remain unchanged. The mock X-Road adapter remains present.

Verification completed: the targeted 16 blood-bank cases passed after both appended migrations, and the full backend suite passed. Frontend typecheck/build and the 17-changelog checker passed. A fresh backend smoke instance applied both migrations and returned HTTP 200 for health, Swagger and OpenAPI, including settings, recent-donation and closeout paths; that temporary instance was stopped. Restart the pre-existing backend on port 18440 before using the new API. The settings file emits ISO dates; tests use the OS temporary directory after Windows/Drive file locking. Standalone Jackson configuration resolved the missing Spring Jackson 2 bean. No real donor IDs were added.

### 2026-11-21 - Quarantine prompts, operation completion, and donor cooldown summary

The user requested that the operation action read “Complete operation,” that reserved units be quarantinable with a warning and replacement prompt naming the requested blood type and procedure date, and that donors show their last recorded donation and cooldown days remaining.

Updated the confirmed blood-bank specification and implemented the requested UI and API data:

- Reserved inventory rows can now be quarantined. The UI identifies the scheduled operation, warns that the unit was for a patient of the requested blood type on the operation date, and offers a compatible available replacement. If no replacement is selected, it explicitly warns that the operation has a unit gap; a failed replacement is surfaced as an error after quarantine.
- Renamed the operation action and completion dialog/success message to “Complete” / “Operation completed.”
- Donor list responses include the latest donation date and days remaining in an applicable low-volume cooldown, calculated against presenter-controlled time; the donor table displays both values.
- Added the seventeenth business integration test for last-donation and cooldown summary. Existing quarantine coverage verifies reservation release, operation metadata, history preservation, and replacement allocation.

Verification: all 17 `BloodBankBusinessRulesIT` tests passed in an isolated Gradle output directory. Frontend typecheck and production build passed; Vite reported its existing large-chunk advisory. `git diff --check` passed. The normal Gradle output path remains blocked by a Windows/Drive `desktop.ini` file lock, so the passing test run used an isolated build directory. The frontend has no component-test runner configured, so the visual warning/modal interaction still merits a manual browser walkthrough. The updated backend is running locally on port 18440 and the donors API returns the new fields. No migrations or real donor identifiers were added.

### 2026-11-21 - Simulated-date footer and database shutdown

The user asked to show the current application date at the bottom right on every blood-bank screen. Added a fixed footer that displays the configured simulated date and updated the confirmed specification. Frontend `npm run typecheck` passed.

Stopped only the project's `postgres` compose service with `docker compose -f .\\docker\\compose.yaml stop postgres`. `docker ps` then showed no running containers. The PostgreSQL volume was not removed, so database data is preserved for a later restart. The local backend and frontend processes were left running; database-backed requests will fail until PostgreSQL is started again.

Read the user's assessment PDF: the deliverable must extend the provided template with its own component (schema, REST API, X-Road adapter, UI, tests, and written spec), and individual work must be traceable in version-control history. The criteria do not require Docker/containerization. The existing compose file runs PostgreSQL only. A complete container stack is an optional packaging improvement, not a stated assessment requirement. To start the submission setup safely, prepared a separate local copy at `C:\\Users\\nousi\\My Drive\\TalTech\\IT technologies\\ite4120-blood-bank-submission` on branch `submission/blood-bank`, preserving template Git history while removing its `origin` remote so it cannot accidentally push to the template. The copy retains the Animals example as a template reference, includes the blood-bank work and diary, excludes generated/local settings and editor state, and has no submission remote or commits yet. No files were moved from the original checkout.

The built-in donation seeds are standard accepted donations. At that time the implementation applied cooldown only after below-minimum donations; the user subsequently clarified that every recorded donation attempt should trigger cooldown, and the next log entry documents that correction. The date-footer frontend typecheck and production build both passed. The PostgreSQL service remains stopped with its volume intact.

### 2026-11-21 - Cooldown applies to every recorded donation attempt

The user clarified that donor safety cooldown applies after any recorded attempt: accepted donations of any collected volume and rejected/failed donation attempts, not only below-minimum collections. Updated the confirmed specification, user story, donation form guidance, donor-table policy and tests. The cooldown is now computed from the latest recorded donation date regardless of result. Low-volume donations still additionally create the traceable discarded unit. Recent-donation warnings remain independent; configurable shorter cooldowns can expire while a longer warning is still shown.

Added coverage that accepted and rejected attempts trigger the cooldown and can proceed after it expires; changed donor cooldown display coverage to use an accepted donation; adjusted multi-unit tests to use distinct donors because repeated donations to one donor are now correctly prevented during cooldown. All 18 blood-bank business integration tests passed. Frontend production build passed (existing large-bundle advisory only); `git diff --check` passed. The same confirmed changes were synchronized into the local submission copy on `submission/blood-bank`; no commit or remote was created.

### 2026-11-21 - Confirming cleanup scope and correcting the specification

The user asked whether the Animals example contains capabilities missing from the Blood Bank project before removing the pet-demo functionality. Compared the example and blood-bank implementation. Decision: do not copy pet-specific behavior such as animal records, owner-registry lookup, or pet-record lifecycle. Retain the shared foundations the Blood Bank needs (application shell, local mock authentication, database/audit configuration, error handling, API documentation, and UI dependencies). The user approved this cleanup direction and the plan to make Docker run the whole app, then receive step-by-step local setup and presentation guidance.

During comparison, found the confirmed Blood Bank specification incorrectly described `GET /api/bloodbank/operations` as a paginated, searchable endpoint and described the operations screen as a `ResourceList`. Corrected the spec to match the implemented plain list endpoint and Ant Design table, its displayed allocation/shortage counts and actions, and the inline operation-scheduling form. No implementation or Animals files have been removed yet; cleanup must preserve the shared foundations and the approved project behavior.

The local submission repository is on `submission/blood-bank`, tracking `origin/submission/blood-bank`; the user pushed the initial project commit `87ee040` to their GitHub repository. This specification correction is not committed or pushed yet. Continue recording each meaningful change, command, verification result, and decision here; the user identified the project log as especially important to assessment traceability. Next: verify this documentation edit, then plan the Animals-demo removal and full-stack Docker setup as separate manageable steps with the user.

### 2026-11-21 - Submission repository published and work resumed step by step

Guided the user through preparing and publishing the separate submission copy in small, confirmed steps, explaining Git concepts in beginner-friendly language. The user opened the prepared folder, created an empty GitHub repository named `ite4120-blood-bank-submission`, and used PowerShell in the local copy. Verified the active branch was `submission/blood-bank` and reviewed its pending Blood Bank/template-integration files. The user staged the intended project with `git add -A`; Windows reported LF-to-CRLF notices for three Markdown/TSX files, which were warnings rather than failed staging. `git status --short --branch` confirmed the files staged; `git diff --cached --check` completed cleanly. The user created commit `87ee040` (`Add blood bank component`; 44 files changed, 3292 insertions, 20 deletions), added `origin` at `https://github.com/nousiasgiannakis/ite4120-blood-bank-submission.git`, verified fetch/push URLs, and successfully pushed `submission/blood-bank` to GitHub. Git confirmed the branch tracks `origin/submission/blood-bank`. No push or commit was performed by the assistant.

The user said the earlier long instruction list felt overwhelming and requested one-step-at-a-time guidance with confirmation at each step. Continue using short, clearly explained steps for the planned cleanup and Docker demonstration. The user then approved removing pet-specific functionality while retaining shared infrastructure the Blood Bank needs, and approved making Docker run the whole application before receiving guided local setup/presentation instructions. Before that cleanup, compared the example with the Blood Bank and concluded there were no pet-domain features worth copying; shared app shell/auth/database-audit/error/OpenAPI foundations remain necessary. The current working tree contains the corrected specification and this project-log update, both still uncommitted and unpushed after the initial commit. The user explicitly emphasized that assessment-related decisions, work, commands, test outcomes, and next steps must continue to be recorded in this diary.

Verification/status at this log entry: the full backend Gradle test suite had passed in the submission copy before publication; the prior frontend typecheck/production build and initial `git diff --check` were also recorded above. The later specification correction was checked with `git diff --check` and only changed `docs/src/specifications/BLOOD.01-blood-bank.md` and `PROJECT_LOG.md`. No Animals functionality has yet been deleted, no Docker packaging changes have been made, and the spec/log changes have not yet been committed or pushed. Earlier entries saying there was no submission commit/remote describe the repository state at those earlier points; they were superseded by the successful publication described here.

### 2026-11-21 - Refreshing fictional presentation data

The user asked to replace the application's current starting dataset with new fictional data that visibly demonstrates the implemented workflows and handling history. The user had previously emphasized keeping this diary complete for assessment, so record the requested goal and this implementation/verification trail here.

Updated the confirmed Blood Bank specification and README to describe a replacement demo fixture: 12 fictional donors, 12 donation attempts (accepted, rejected and below-minimum), 11 units covering available, reserved, transfused, quarantined, pending-disposal, discarded and expired states, and four operations. The examples include a planned AB-positive operation with one of two units reserved (to demonstrate shortage and quarantine/replacement), a completed operation with one transfused and one returned unit, recent rejected/low-volume donor cooldowns, and chronological event histories. Fixture dates are relative to the database date at migration time.

Per the repository's Liquibase rule, did not edit the released demo changesets. Added an appended `11-presentation-data.sql` changeset and registered it after the existing changesets. In the demo context, it removes only the fixed legacy sample identifiers (`D-001` through `D-008`, `OP-001` through `OP-004`) and their dependent unit, allocation, donation and event rows, then inserts the replacement fixture. It does not truncate tables or remove records with other identifiers. Added `presentationSeedDataShowcasesDonationAndUnitLifecycles` to `BloodBankBusinessRulesIT` before implementing the migration; the first targeted run failed as expected because the old fixture lacked the requested new records. After the migration was added, the targeted integration test passed on a fresh Testcontainers PostgreSQL database.

Verification: the full backend Gradle suite passed; `BloodBankBusinessRulesIT` reports 19 tests, zero failures/errors. `scripts/check-changesets.ps1` passed with 18 changelogs scanned, and `git diff --check` passed. No frontend code changed. The new migration and seed changes are local and uncommitted/unpushed; on the user's existing local database, the appended demo-context migration will replace only the known old seed records at the next backend startup. Existing user-created rows under other codes are preserved. Next step, when the user is ready: guide them one step at a time to start the local app and visually verify the new presentation dataset, then continue with the separately approved Animals cleanup and whole-app Docker setup.

### 2026-11-21 - Guided Visual Studio local startup

The user asked for explicit setup instructions in this chat and prefers to view the UI in Visual Studio's embedded browser rather than a personal browser. Explained that the assistant cannot see or control the user's Visual Studio terminal; the user can share pasted output to confirm each small step. Agreed to proceed one step at a time.

Docker Desktop was running. The user first ran `docker compose -f .\docker\compose.yaml up -d` from the original `Project_Pets` checkout, which started container `ite4120-postgres-1`. The assistant identified the wrong checkout, guided the user to switch the Visual Studio PowerShell working directory to `C:\Users\nousi\My Drive\TalTech\IT technologies\ite4120-blood-bank-submission`, and then stop only the original checkout's `postgres` service with Compose `stop` (preserving its volume/data). The user then ran `docker compose -f .\docker\compose.yaml up -d` in the submission checkout; Compose confirmed `ite4120-postgres-1` started there. The submission database is running. The next local step is run ` .\scripts\run-backend.ps1` from the submission checkout; this waits for PostgreSQL health and starts Spring Boot with the local profile, applying the new Liquibase demo-data changeset. Keep the terminal open and wait for the successful Spring Boot startup log. The user ran ` .\scripts\run-backend.ps1` in the submission checkout. PostgreSQL was already running and healthy; Liquibase successfully applied `bloodbank-11-presentation-data` (one new changeset, 43 total), reporting 169 rows affected. Spring Boot then failed to bind port 18440 because it is occupied. Inspected the local listener without stopping it: PID 23844 is `java.exe` running the backend from the original `Project_Pets\session-state\gradle-live\animals-register` build, with `--spring.profiles.active=local`. Thus the submission database migration succeeded, but the submission backend is not running yet. Safest next step is to stop the original backend gracefully by pressing Ctrl+C in the Visual Studio terminal that started it, then retry ` .\scripts\run-backend.ps1` in the submission checkout. The user then reported closing the original terminal and asked whether changing ports would be simpler. The verified original backend still owns port 18440 (PID 23844). Moving the submission backend to another port is possible but also requires updating the Vite `/api` proxy target in `frontend/vite.config.ts` (and maintaining that configuration), so prefer stopping only the already-identified original backend PID rather than creating a port mismatch. The user confirmed stopping only PID 23844 with `Stop-Process -Id 23844` in their Visual Studio terminal. This stopped the original-project backend without stopping either PostgreSQL container or deleting database data. The port-change alternative was not used. Next retry ` .\scripts\run-backend.ps1` in the submission checkout. After successful backend startup, use a second Visual Studio terminal to run ` .\scripts\run-frontend.ps1`, then open the local UI in Visual Studio's Web Browser tool window if available. Confirm the built-in browser menu/navigation with the user at that stage. The user wants confirmation after each step; do not overwhelm with the complete procedure at once.

The user confirmed stopping only PID 23844 with `Stop-Process -Id 23844`; this stopped the original-project backend without stopping either PostgreSQL container or deleting database data. The port-change alternative was not used. A subsequent long-lived backend restart attempt reported exit code 255/port conflict; inspected current state instead of asking the user to repeat blindly. Submission PostgreSQL is healthy; a backend Java process PID 24012 runs from the submission checkout and responds 200 at `/actuator/health` and `/swagger-ui.html`. A Vite process PID 23924 serves the frontend from the original `Project_Pets` checkout on port 18640. Direct unauthenticated API requests return 401 as expected; requests through Vite's proxy with local mock `Authorization: Bearer alice` return 200 and seeded data from `/api/bloodbank/donors`, `/units` and `/operations` (including new donor codes and varied units). Thus backend and UI endpoints are available, though the current frontend process originates from the original checkout; prefer stopping that specific Vite PID and starting the frontend from the submission checkout before presentation if needed. A later Vite shell reported `ready` on port 18640, but a fresh live process/port check found no listener on 18640; do not assume the frontend is currently running. Backend remains available at port 18440, and authenticated requests through the proxy while it was available returned seeded donor/unit/operation JSON. Current next step: start Vite explicitly from the submission checkout with ` .\scripts\run-frontend.ps1` in a second Visual Studio terminal, then verify port 18640 responds before opening the UI in Visual Studio's embedded Web Browser. This supersedes the earlier statement in this paragraph that PID 23924 was still serving; process and port status can change, so re-check before stopping anything.

The user then confirmed PID 23924 was stopped and ran ` .\scripts\run-frontend.ps1` from the submission checkout in a second Visual Studio terminal. First-run `npm ci` installed 225 packages in 32 seconds; Vite 6.4.3 reported ready at `http://localhost:18640/`. npm reported 4 audit findings (1 moderate, 3 high) and an esbuild install script not yet approved; these were reported to the user as install output, and no automatic `npm audit fix` was run. A subsequent listener check found Vite PID 5760 on port 18640 and the submission backend PID 24012 on port 18440. Next: guide the user to open `http://localhost:18640/bloodbank/units` using Visual Studio's built-in browser (View > Other Windows > Web Browser, if available) and confirm the screen loads. The user's browser preference remains Visual Studio-embedded rather than their personal browser.

The user reported that the Visual Studio Web Browser window is not present in the menus and asked whether a package must be installed. Clarify that no npm/application dependency is needed for this IDE feature; first check Visual Studio's command search for a Web Browser command. The user shared a screenshot of Visual Studio Feature Search for “Web Browser.” The results show settings, Object Browser, Web Site, and Browser Link Dashboard, but no command to open a general embedded browser window. This confirms no project package is missing; the IDE installation does not expose that browser command in Feature Search. Browser Link Dashboard is not a general-purpose browser for this local React app. Next, explain this to the user and ask whether opening the running local URL in Microsoft Edge is acceptable; do not launch it without the user's confirmation.

### 2026-11-21 - Confirmed operation scheduling and inventory lifecycle refinements

After receiving design feedback, the user confirmed implementation, specified that today's operations belong in the middle, chose farthest-future-first order and explicitly excluded patient IDs. The confirmed fixture offsets are `+5, +5, +2, +2, +1, 0, 0, 0, -1, -2, -2, -2, -2, -5, -5`. The initial suggestion to sort nearest-future first was superseded by this explicit user choice. All scheduling calculations use the presenter-controlled simulated date.

Updated `docs/src/specifications/BLOOD.01-blood-bank.md` and `docs/src/user-stories/BLOOD-US-001.md` before adding six new integration tests. Tests cover exact presentation offsets, four selectable surgery rooms, restricted operation editing, rejection of early closeout, cancellation and reservation release, delayed/on-time/expedited outcomes, pending disposal after expiry, conditional restoration, and inventory ordering. The old closeout test now schedules its operation for today to preserve its original objective under the new completion guard.

Added append-only Liquibase changesets 12 and 13; changesets 11 and earlier were not modified. Change 12 adds the surgery-room reference table, migrates existing hospital labels, stores the original schedule/completion timestamp, converts expired units to `TO_BE_DISCARDED` while retaining `EXPIRED` events, and enforces the revised status set. Demo-context change 13 removes only the old fixed `DEMO-*` fixture records, arranges the 15-operation presentation schedule and demonstrates delayed, expedited and cancelled outcomes. Operation code and requested blood type are excluded from the update DTO; planned operations can change only schedule, surgery room and required unit count. Cancellation releases active reservations safely. Closeout rejects future scheduled dates and completion variance is calculated against the immutable original date.

The API now lists four surgery rooms and provides planned-operation update/cancel actions. The UI uses room dropdowns, shows signed simulated-day offsets and timing assessment, highlights today, prompts to edit or cancel when completion is attempted early, hides Restore for expired stock, distinguishes expired pending-disposal units, and orders inventory by availability with expired/terminal stock last. No patient identifier was introduced. README and this log were updated alongside the spec.

Verification: the test-first run initially failed to compile because the new API/model methods did not yet exist, as expected. First implementation runs exposed extra legacy `DEMO-OP-*` fixture rows and a future-dated closeout test; the presentation migration now removes only those fixed seed rows, and the closeout test schedules today. Final `./gradlew test` passed (including the 25 BloodBankBusinessRulesIT cases and migrations-from-empty), `npm run build` passed (runs `tsc -b` before Vite), `scripts/check-changesets.ps1` passed with 20 changelogs scanned, and `git diff --check` passed (Git emitted only its existing LF-to-CRLF working-tree warnings). The frontend build retains the existing Vite chunk-size warning; no dependency changes were needed. The work remains local and uncommitted. Manual browser review was not performed in this coding session; restart the submission backend to apply changelogs 12/13 and open the operations/inventory screens for presentation.

### 2026-11-21 - Reset local Docker database and restarted the updated backend

At the user's request, stopped the previously running submission backend (PID 24012), ran `scripts/reset-db.ps1`, and started `scripts/run-backend.ps1` from the submission checkout. The reset script executes Compose `down -v` then `up -d`; it removed the disposable `ite4120_pgdata` volume, so all database records from the prior local database were deleted before Liquibase rebuilt the schema and demo fixtures. PostgreSQL is healthy and the backend is responsive at port 18440. Verified with the local mock-auth API (`Authorization: Bearer local`): health is `UP`, `/api/bloodbank/operations` returns 15 entries with offsets `5,5,2,2,1,0,0,0,-1,-2,-2,-2,-2,-5,-5`, `/api/bloodbank/surgery-rooms` returns four rooms, `/api/bloodbank/units` returns 11 units, and the existing frontend at port 18640 returns HTTP 200 for `/bloodbank/operations`. No code changes or commits were made as part of the reset.

### 2026-11-21 - Procedure allocation indicators and friendly blood-type labels

The user asked that completed/cancelled procedures no longer appear incomplete in the operations table, that allocated/needed counts be replaced with compact boxes, and that blood types display in familiar notation. Updated the confirmed spec to require no shortage/allocation UI for terminal operations, one box per required unit with active reservations shown as filled red boxes, and display-only labels `O+`, `O-`, `AB+`, `AB-`, `A+`, `A-`, `B+`, `B-`. Internal values remain unchanged (`O_POS`, etc.); use the letter O, not zero, for standard blood-group notation.

Added Node built-in presentation tests and `npm test` command without adding dependencies. The three tests cover hiding allocations for completed/cancelled procedures, the slot count/filled state, all blood type mappings and unknown-code fallback. Ran tests test-first (failed before helper creation as expected), then implemented a small shared helper and integrated it into the UI. Planned procedures show compact accessible boxes; terminal procedures show neither unit shortages nor allocation controls. Updated all blood-type UI labels including forms, inventory, operation rows, unit dropdowns and quarantine/completion dialogs, preserving canonical form values. Verified `npm test` (3/3 passed) and `npm run build` (typecheck and bundle passed; existing chunk-size warning remains).

At the user's request, reset the disposable Docker database with `scripts/reset-db.ps1`, which removed the `ite4120_pgdata` volume and its previous records before recreating PostgreSQL. Restarted the backend from the submission checkout, allowing Liquibase to build the schema and fixtures from empty. Verified `/actuator/health` reports `UP`, `/api/bloodbank/operations` contains 15 entries in the expected order (`5,5,2,2,1,0,0,0,-1,-2,-2,-2,-2,-5,-5`), surgery rooms contain four entries, units contain 11 entries, and `http://localhost:18640/bloodbank/operations` returns HTTP 200. Backend and frontend remain running on ports 18440 and 18640. Changes remain local and uncommitted.

### 2026-11-21 - Confirmed final polish, Swagger scope and Docker Compose packaging

The user agreed that past-dated operations should retain allocation boxes whenever they remain `PLANNED`; completion/cancellation is the only condition that hides those indicators. The user requested two fictional donors with old donation attempts and zero cooldown so a fresh donation can be demonstrated. For deployment, the user accepted the recommendation of a one-command Docker Compose stack rather than combining PostgreSQL and the application into one container. The requested final scope also includes restricting Swagger to the Blood Bank API, adding tests for these behaviors, and cleaning project documentation.

Updated confirmed BLOOD.01 with criteria for past planned-operation indicators, two immediately eligible returning donors, Blood Bank-only OpenAPI, and whole-app Compose startup. Added the frontend regression test and two backend integration tests before implementation; the initial runs failed on the existing past-operation behavior, missing demo donors and unrestricted Swagger as expected. Implemented status-only visibility for planned-operation indicators; added append-only changeset 14 for two fictional donors with rejected attempts 180/240 days ago; restricted springdoc to `/api/bloodbank/**`; added a single-image Spring Boot + static React app with a separate persistent PostgreSQL service, health checks, non-root runtime and temporary BuildKit token secret. Added SPA forwarding so deep links work from the packaged app.

Updated README/startup flow, mdBook title/navigation/start page, Blood Bank manuals, and user story; removed obsolete Animals details from the public README/docs navigation while retaining the template starter source. Documented token scope, other-computer startup, data persistence/deletion and port overrides. Docker's Windows build revealed the Gradle wrapper CRLF issue; Dockerfile now normalizes the wrapper before running it. The image was then built successfully.

Verification: frontend presentation tests passed (3/3); `npm run build` (TypeScript plus Vite) passed with the existing bundle-size advisory. Full `./gradlew test --console=plain --no-daemon` passed, including migrations-from-empty and tests for ready donors and Blood Bank-only OpenAPI. `scripts/check-changesets.ps1` passed with 21 changelogs; `git diff --check` passed with only existing LF-to-CRLF notices. Compose config validated. End-to-end container verified healthy at default host port 18440, operations page HTTP 200, 22 Blood Bank API paths, no Animals/registry terms in OpenAPI, 14 donors, 15 operations in required offset order, and donors D-113/D-114 each have cooldown 0. App and PostgreSQL are running; local Docker data remains persisted.

The repository's AGENTS.md explicitly prohibits committing to `main`. The user requested publication to GitHub; commit and push only to the existing `submission/blood-bank` branch, then explain that a PR/merge is needed to update `main`. No changes have yet been committed or pushed.

### 2026-11-21 - Docker presentation auth-mode fix

The Dockerized UI showed "Authentication is not configured" because the frontend attempted to load `/shell/config.js` and defaulted to OIDC-mode behavior when runtime auth settings were unavailable. Two changes were applied: backend security now permits `/shell/**` as a public static path, and frontend build output now includes `frontend/public/shell/config.js` with `window.APP_ENV.AUTH_MODE = 'mock'` for local presentation mode. After rebuilding the compose stack, the user should open `http://localhost:18440/bloodbank/operations` and hard-refresh once to clear cached assets.

### 2026-11-21 - Clarified token handling and local env file

Re-verified running compose stack: both containers healthy, `/shell/config.js` returns `window.APP_ENV = { AUTH_MODE: 'mock' }`, and `/bloodbank/operations` does not include the auth configuration error text. The GitHub token is confirmed to be build-time only (for private package download), not the cause of the runtime OIDC message. Added `.env.example` at repository root so the user can keep `GITHUB_ACTOR` and `GITHUB_TOKEN` in a local `.env` file, and updated `.gitignore` to ignore `.env*` except `.env.example`.

### 2026-11-21 - Runtime shell config bootstrap in frontend HTML

Root cause for recurring browser OIDC error: `frontend/index.html` did not include `<script src="/shell/config.js"></script>`, so runtime `window.APP_ENV` values were never loaded before app startup. Added the shell config script tag in `<head>`, then rebuild/restart is required so the packaged static `index.html` includes it.

### 2026-11-22 - Completed first-time setup guidance and missing notes

Captured the missing troubleshooting details from the prior session: repeated Docker builds failed with npm `E401` even after `.env` update because the active PowerShell session still held an old `GITHUB_TOKEN`; after syncing session environment from `.env`, compose build succeeded and the application container was rebuilt with updated static frontend files. Verified healthy containers, verified `/shell/config.js` returns `AUTH_MODE: 'mock'`, and verified served HTML now includes `/shell/config.js` bootstrap.

Updated `README.md` with a non-technical six-step quick-start path for first-time presenters: create `.env` from `.env.example`, fill `GITHUB_ACTOR`/`GITHUB_TOKEN`, run compose, open the operations URL, and use `Ctrl+F5` once if a stale auth page is cached.
