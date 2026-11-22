# BLOOD.01 · Blood-bank tracking and allocation

> **BLOOD.01** · state **Confirmed** · traces from [BLOOD-US-001](../user-stories/BLOOD-US-001.md)
> · source `backend/src/main/java/ee/taltech/ite4120/bloodbank/`, `backend/src/main/resources/bloodbank/db/changelog/`, `frontend/src/pages/`

## Description

A local, fictional blood-bank component for recording donations, blood units, operations that need blood, unit allocation, and handling history. It supports three primary roles:

- donation employees record donors and donations;
- doctors or hospital staff schedule operations and blood requests;
- central blood-bank staff view inventory, allocate units, and review history.

Donors do not use the application in the course scope. The component does not integrate with a real population, hospital or donation registry. Its external interoperability is a mock X-Road service used in test or local environments.

Excluded: real authentication, real medical decisions, live X-Road, patient identities, clinical laboratory certification, transport dispatch and multi-tenancy.

## Local demonstration data

The minimal local presentation fixture and its reset behavior are defined by [BLOOD.02](BLOOD.02-presentation-reset-draft.md), which supersedes the earlier large demo fixture. Demonstration dates are relative to the retained simulated date. A fresh local database receives the fixture; an existing database retains its records until the user explicitly confirms a destructive reset.

Ordinary runtime handling events remain append-only. The explicitly confirmed local demo reset is the exception: it deletes all Blood Bank business records and histories, including user-entered records, and replaces them with the fixture; unrelated platform data and reference tables are retained.

## Data model

| Table | Field | Type | Rules |
| --- | --- | --- | --- |
| `bloodbank.blood_type` | `code` PK | text | reference list: O_NEG, O_POS, A_NEG, A_POS, B_NEG, B_POS, AB_NEG, AB_POS |
| | `name` | text | display name |
| `bloodbank.surgery_room` | `code` PK | text | one of four fictional selectable surgery rooms |
| | `name` | text | display name |
| `bloodbank.donor` | `id` PK | bigint | from `core.seq_id` |
| | `donor_code` | text | required; application prevents reuse after retirement and explicitly rejects ambiguous legacy duplicates |
| | `display_name` | text | required, ≤255; fictional name only; editable |
| | `blood_type_code` | text | required; FK → blood_type; immutable |
| | `external_last_donation_date` | date | nullable, editable; external donation, not after simulated today |
| | `sys_*` | — | platform columns, trigger-managed |
| `bloodbank.donation` | `id` PK | bigint | from `core.seq_id` |
| | `donor_id` | bigint | required; FK → donor; immutable after creation |
| | `donated_on` | date | required; not after the simulated current date; editable |
| | `volume_ml` | integer | positive and no greater than the configurable maximum; editable; below the configurable minimum is recorded as `LOW_VOLUME` |
| | `result` | text | `ACCEPTED`, `REJECTED`, or `LOW_VOLUME`; editable with unit-lifecycle restrictions |
| | `sys_*` | — | platform columns, trigger-managed |
| `bloodbank.blood_unit` | `id` PK | bigint | from `core.seq_id` |
| | `unit_code` | text | required; unique among active rows |
| | `donation_id` | bigint | required; FK → donation |
| | `blood_type_code` | text | required; FK → blood_type |
| | `status` | text | `AVAILABLE`, `RESERVED`, `TRANSFUSED`, `QUARANTINED`, `TO_BE_DISCARDED`, or `DISCARDED`; expiry is recorded by `EXPIRED` event while status is pending disposal |
| | `expires_on` | date | calculated from donation date plus configurable shelf-life days |
| | `sys_*` | — | platform columns, trigger-managed |
| `bloodbank.operation` | `id` PK | bigint | from `core.seq_id` |
| | `operation_code` | text | required; unique among active rows; immutable |
| | `surgery_room_code` | text | required; FK → surgery_room |
| | `scheduled_at` | timestamp | required; cannot be in the past when created; editable while planned |
| | `original_scheduled_at` | timestamp | immutable initial schedule used to classify delay/expediting |
| | `requested_blood_type_code` | text | required; FK → blood_type; immutable |
| | `required_units` | integer | required; 1–10 inclusive and cannot be less than active reservations; editable while planned |
| | `status` | text | `PLANNED`, `COMPLETED`, or `CANCELLED` |
| | `completed_at` | timestamp | simulated completion date/time; nullable until completion |
| | `sys_*` | — | platform columns, trigger-managed |
| `bloodbank.unit_allocation` | `id` PK | bigint | from `core.seq_id` |
| | `unit_id` | bigint | required; FK → blood_unit |
| | `operation_id` | bigint | required; FK → operation |
| | `allocated_at` | timestamp | required |
| | `state` | text | `ACTIVE`, `CANCELLED`, or `USED` |
| | `sys_*` | — | platform columns, trigger-managed |
| `bloodbank.unit_event` | `id` PK | bigint | from `core.seq_id` |
| | `unit_id` | bigint | required; FK → blood_unit |
| | `event_type` | text | append-only handling event including donation, availability, reservation, transfusion, quarantine, discard, restore, return, and expiry |
| | `occurred_at` | timestamp | required |
| | `operation_id` | bigint | nullable; FK → operation |
| | `note` | text | optional, ≤500 |
| | `sys_*` | — | platform columns, trigger-managed |

All identifiers are strings for business-facing codes. Internal IDs are database-generated bigint values. Every identifier and status is visible in its data shape and not inferred as a number. Fictional presentation codes do not use a `DEMO-` prefix; they are not real donor identifiers.

## Presenter configuration and simulated time

The presenter can update settings from the Blood-bank settings screen. Settings are persisted in the local database and take effect immediately without restarting the application. On first upgrade, a legacy local JSON file is imported once if present; subsequent edits to that file are not applied. The checked-in example documents defaults.

| Setting | Default | Effect |
| --- | --- | --- |
| `shelfLifeDays` | 40 | Added to donation date to calculate unit expiry |
| `minimumDonationMl` | 400 | Smaller positive collections are recorded as `LOW_VOLUME` and create a non-allocatable discarded unit for traceability |
| `maximumDonationMl` | 550 | Collections above this value are rejected as invalid input |
| `cooldownDays` | 90 | Blocks a new attempt after any recorded donation attempt, including accepted, rejected and low-volume results, until this many simulated days have elapsed |
| `recentDonationWarningDays` | 90 | Shows prior donation records as a duplicate-entry warning; the warning itself does not block a new attempt after cooldown ends |
| `rowsPerPage` | 10 | Shared page size for Blood Bank tables, configurable from 1 to 100 |
| `simulatedDate` | Current date on first start | Presenter-controlled date used for donation validation, donor cooldowns, expiry and operation scheduling; advancing it triggers expiry processing |

The settings endpoint validates minimum ≤ maximum, positive shelf-life/cooldown/warning values, and a simulated date. The presenter can advance or reset the simulated clock. Clock changes are recorded in the system event stream when they cause unit expiry; they do not change the computer's actual date.

## Donation correction and unit handling rules

- A donation employee may edit donation date, volume and result; donor and donation identity remain immutable.
- Donation date cannot be after simulated today. Every recorded donation attempt starts the configured donor cooldown, regardless of result or volume. A positive volume below the configured minimum is retained as `LOW_VOLUME` and creates a unit with `DISCARDED` status; a volume over the configured maximum is refused and is not recorded. A new donation attempt during cooldown is refused.
- Creating another donation for a donor with a record inside the warning window returns the matching records for a UI warning and edit/new choice. The warning itself is not a block; the independent cooldown after any recorded attempt may still prevent a new attempt.
- Changing a normal accepted donation to rejected is allowed only while its unit is unallocated and its lifecycle permits correction; disposal is recorded as pending, not silently confirmed. A reserved or transfused unit cannot be rejected through donation correction.
- A unit with a condition concern can be moved to `QUARANTINED` / `TO_BE_DISCARDED` while staff decide, including while it is reserved for a future operation. It cannot be allocated. Confirmed disposal becomes `DISCARDED`. If it had a future-operation reservation, the reservation is released and the UI warns which requested blood type and surgery date were affected, then prompts staff to replace the unit or shows the resulting shortage.
- When a unit reaches its expiry date under simulated time, its status becomes `TO_BE_DISCARDED` and an `EXPIRED` event records why it is pending disposal. It is never allocatable while pending. A quarantined or pending-disposal unit may be restored only if its expiry date is still after simulated today; the API refuses restoration otherwise and the UI hides Restore. If the presenter moves the clock back so it is unexpired, restoration is allowed and logged.
- Confirming physical disposal is irreversible and requires a UI confirmation. An erroneous pending-disposal decision may be corrected before physical disposal by restoring an unexpired unit; a confirmed discarded unit cannot be restored.
- Completing an operation records which reserved units were transfused. Completion is refused while the scheduled date is in the future; staff must edit the time slot to today or a past date, or cancel the operation. Unused reservations return to `AVAILABLE` when unexpired; units at or past expiry move to `TO_BE_DISCARDED`. Cancellation releases reservations using the same expiry rule. Unit identifiers and prior allocations/events remain in history.
- An operation's code and requested blood type are immutable. While planned, staff can change its surgery room, schedule and required unit count; the required count cannot be reduced below active reservations. `original_scheduled_at` remains unchanged. Completed operations are classified `ON_TIME`, `DELAYED`, or `EXPEDITED` by comparing the simulated completion date with the original scheduled date; cancelled operations display `CANCELLED`.
- Operations show their signed day offset from simulated today and sort by scheduled time descending: farthest future first, followed by nearer future, today, and then past dates (e.g. `+5, +5, +2, +2, +1, 0, 0, 0, -1, -2`). Today's rows receive a subtle highlight. Inventory sorts AVAILABLE first, RESERVED second, other actionable states next, and TRANSFUSED/DISCARDED/expired-by-date items last.
- Every event is append-only. User corrections add events; they do not erase or rewrite handling history.

### Confirmed November 2026 changes

- A newly created unexpired unit for an accepted donation starts `QUARANTINED`, not available, including a unit newly created by correcting a rejected donation. Routine corrections to an existing unit preserve its applicable lifecycle. Staff explicitly release an unexpired quarantined unit after testing via the restore action, which records an event; no actual laboratory integration is implied. Rejected, low-volume, and expired donations retain their non-available lifecycle rules. Existing inventory and fixtures are not retroactively changed.
- Physical discard is irreversible. Before confirming it, the UI clearly warns that the action cannot be undone. Pending disposal may still be restored while unexpired.
- An available unit can be allocated only when its expiry date is strictly after both simulated today and the operation date. Backend validation is authoritative; selection controls reflect it. Correcting a reserved unit's donation date must not leave the reservation expiring on or before its operation. Procedure dates and times are entered and displayed in UTC, and operation-date expiry comparisons use the UTC calendar date consistently.
- When a planned operation is rescheduled to a date on or after any assigned unit's expiry, the UI identifies the affected units and offers compatible, currently available replacements valid on the new date; no automatic cross-procedure swapping. After confirmation, saving atomically releases affected reservations, returns still-unexpired units to availability, records the events, and leaves visible shortages. Replacement selection is an explicit subsequent allocation. The API enforces the release independently of the UI.
- Inventory shows remaining whole calendar days from simulated today to expiry. A positive remainder is divided into bands using current configured shelf-life `S`: each band gets `floor(S/4)` days; distribute `S mod 4` additional days to red, orange, then yellow, then green. Starting with day 1, the bands are red, orange, yellow, green; values greater than S remain green. Remaining zero or less is expired and presented distinctly. Example S=42: red 1–11, orange 12–22, yellow 23–32, green 33–42. Changing configuration changes band thresholds, not existing expiry dates. Text/tooltip identifies remaining days and color; do not rely on color alone.
- Planned operation allocation boxes have black borders; each allocated unit uses the same expiry color calculated against the planned operation date, and unallocated boxes remain empty. Allocation options use a readable color indicator and show remaining days on the operation date. Ineligible units are disabled. The fixed simulated-date footer is enlarged.
- Donation edit offers an explicitly confirmed irreversible audited void, not a hard delete. It removes the voided donation and associated unit from ordinary inventory and donation lists and excludes it from future cooldown calculations while preserving event history. Refuse void for a reserved, discarded, or transfused unit, including low-volume discarded units, or a unit that has ever been physically discarded or transfused; reject these cases with an explicit conflict. Record the void, including for donations without units.
- A donor's display name and optional external last donation date can be edited; donor code and blood type remain immutable. Reject a future external date. Display and cooldown use the later of the external date and the latest non-voided local donation; clearing the external date is allowed.

## Blood compatibility

For a course demonstration, a unit may be allocated only if the recipient blood type can receive it:

| Requested recipient type | Compatible unit types |
| --- | --- |
| O_NEG | O_NEG |
| O_POS | O_NEG, O_POS |
| A_NEG | O_NEG, A_NEG |
| A_POS | O_NEG, O_POS, A_NEG, A_POS |
| B_NEG | O_NEG, B_NEG |
| B_POS | O_NEG, O_POS, B_NEG, B_POS |
| AB_NEG | O_NEG, A_NEG, B_NEG, AB_NEG |
| AB_POS | all eight types |

## API

| Method + path | Does | Failure answers |
| --- | --- | --- |
| `GET /api/bloodbank/donors` | paginated fictional donors with last recorded donation and cooldown; optional search and retired records | 400 invalid pagination or sort |
| `GET /api/bloodbank/donors/{id}` | read an active donor | 404 |
| `GET /api/bloodbank/donors/by-code` | look up an active or retired donor by exact code | 404 · 409 ambiguous legacy code |
| `POST /api/bloodbank/donors` | register a fictional donor | 400 validation · 409 duplicate code |
| `PUT /api/bloodbank/donors/{id}` | edit display name and external last-donation date | 400 · 404 |
| `DELETE /api/bloodbank/donors/{id}` | retire the donor while preserving history | 404 |
| `POST /api/bloodbank/donors/{id}/reactivate` | reactivate the original donor and retain cooldown | 404 · 409 active or ambiguous code |
| `GET /api/bloodbank/donations` | paginated non-voided donation records | 400 invalid pagination or sort |
| `POST /api/bloodbank/donations` | record donation; apply cooldown after any recorded attempt and low-volume policy | 400 · 404 · 409 cooldown |
| `POST /api/bloodbank/donations/{id}/void` | audit and void an eligible donation | 404 · 409 unit lifecycle conflict |
| `GET /api/bloodbank/donors/{id}/recent-donations` | records inside the configured duplicate-entry warning window | 404 |
| `GET /api/bloodbank/settings` | read local presenter settings | — |
| `PUT /api/bloodbank/settings` | update local presenter settings immediately | 400 invalid configuration |
| `POST /api/bloodbank/settings/clock/advance` | advance simulated date and process expiry | 400 invalid days |
| `POST /api/bloodbank/settings/clock/reset` | reset simulated date to real current date | — |
| `POST /api/bloodbank/units/{id}/quarantine` | quarantine a unit and release any reservation | 404 · 409 |
| `POST /api/bloodbank/units/{id}/mark-discard` | move quarantined unit to pending disposal | 404 · 409 |
| `POST /api/bloodbank/units/{id}/discard` | confirm physical disposal of a pending unit | 404 · 409 |
| `POST /api/bloodbank/units/{id}/restore` | restore a quarantined or pending-disposal unit if unexpired | 404 · 409 expired |
| `GET /api/bloodbank/operations/{id}/allocations` | list units currently reserved for an operation | 404 |
| `POST /api/bloodbank/operations/{id}/closeout` | record transfused unit IDs and return unconsumed units if unexpired | 404 · 400 invalid unit selection |
| `PUT /api/bloodbank/donations/{id}` | correct a donation's date, volume or result; donor and record identity remain immutable | 400 · 404 · 409 unit lifecycle conflict |
| `GET /api/bloodbank/units` | list units filtered by blood type and status | — |
| `GET /api/bloodbank/units/{id}` | one unit record | 404 |
| `GET /api/bloodbank/surgery-rooms` | list the four selectable fictional surgery rooms | — |
| `POST /api/bloodbank/operations` | schedule an operation in a selected surgery room | 400 · 409 duplicate code |
| `PUT /api/bloodbank/operations/{id}` | change a planned operation's schedule, surgery room or required unit count; code and requested blood type are immutable | 400 · 404 · 409 if count is below reservations or operation is not planned |
| `POST /api/bloodbank/operations/{id}/cancel` | cancel a planned operation and release reservations | 404 · 409 |
| `GET /api/bloodbank/operations` | paginated operations with simulated day offset and schedule assessment | 400 invalid pagination or sort |
| `POST /api/bloodbank/operations/{id}/allocations` | allocate an available compatible unit | 400 incompatible or invalid state · 409 unit already allocated · 404 |
| `POST /api/bloodbank/operations/{id}/central-confirmation` | call the mock X-Road allocation service | 502 mock X-Road unavailable · 404 |
| `POST /api/bloodbank/units/{id}/transfuse` | mark an allocated unit as transfused for an operation | 400 · 404 · 409 |
| `GET /api/bloodbank/units/{id}/events` | read-only vein-to-vein handling history | 404 |

Every error is `application/problem+json`. All endpoints require mock authentication in local mode. Swagger UI and OpenAPI JSON expose only `/api/bloodbank/**` endpoints and their referenced schemas; the Animals starter API, its query-parameter models, registry endpoints, and database-only types are excluded.

## X-Road interoperability

The mock service accepts a request containing the operation code, requested blood type and requested unit count. It returns a simple confirmation with a confirmation code and an availability status. The result is stored or surfaced as mock central-authority confirmation, but it is not the sole source of truth for the local unit allocation.

If the mock service is unavailable or returns an invalid answer, the endpoint returns 502. Existing local allocation and unit status remain unchanged; no success response or silent fallback is allowed.

## UI

| Screen | Element | Component | Rules |
| --- | --- | --- | --- |
| Blood units `/bloodbank/units` | table | Ant Design `Table` | unit code, blood type, status, expiry date and remaining days with accessible expiry bands; quarantine or release units, warn before irreversible disposal |
| Unit history | modal | existing Ant Design controls | unit handling events |
| Unit history | list | existing table/list component | chronological events for donation, availability, reservation, transfusion, expiration or discard |
| Operations `/bloodbank/operations` | table | Ant Design `Table` | schedule and black-bordered unit indicators colored by each reserved unit's remaining life on the scheduled date; empty shortages; hide controls for terminal operations; warn and offer compatible available replacements on invalidating reschedules |
| Blood-type labels | tags and option labels | existing Ant Design controls | display the familiar labels `O+`, `O-`, `AB+`, `AB-`, `A+`, `A-`, `B+`, `B-`; API/database continue using canonical codes such as `O_POS` and `O_NEG` |
| Schedule or edit operation | inline form / modal | Ant Design form controls | select one of four surgery rooms; operation code and requested type are fixed after creation; while planned, edit schedule, room and required count (not below reservations) |
| Allocate units | action/form | existing antd or `@helex/ui` controls | choose compatible available unit; show 400/409 problem text; confirm central authority through mock X-Road |
| Settings `/bloodbank/settings` | settings form and simulated clock | existing antd inputs/buttons | edit expiry, minimum/maximum volume, cooldown and warning window; advance/reset simulated date; changes apply immediately |
| Operation completion | action/form | existing antd controls | select units actually transfused; return remaining unexpired reserved units and show shortages |
| Donations `/bloodbank/donations` | table | Ant Design `Table` | date, donor name, volume, result; create and edit actions |
| Donors `/bloodbank/donors` | table | `ResourceList` | search, selection details, creation and links to donor records; shared page size |
| Donor record `/bloodbank/donors/{id}` | view / edit / retire | `ResourceForm` + `useDataController` | edit name and external date; retire without losing history |
| Record or edit donation | form | Ant Design form | fictional donor in create mode; date, volume and result in edit mode; donor cannot be changed; preserve existing unit if it is reserved or transfused |

The UI does not store or display real personal identifiers. Donor names are explicitly fictional demonstration data. Every blood-bank screen displays the configured simulated current date in a fixed footer at the bottom right so presenters can see the active application date.

## Business tests

1. **A rejected donation attempt creates no unit and starts cooldown.** Given a rejected attempt for a known fictional donor, when it is recorded, then it is saved with `REJECTED`, no unit is created, and another attempt is blocked until cooldown ends.
2. **An accepted donation creates one quarantined unit.** Given a new unexpired accepted donation, exactly one unit is created in `QUARANTINED` status with a `DONATED` event; it cannot be allocated until staff explicitly release it after testing.
3. **An incompatible unit cannot be allocated.** Given an operation requesting O_NEG, when an available A_POS unit is selected, then allocation is refused with 400.
4. **A unit cannot be allocated twice.** Given a unit already allocated to an active operation, when a second operation attempts to allocate it, then the second allocation conflicts with 409.
5. **A transfusion requires an active reservation.** In this rule, "reserve" means allocate a unit to a specific operation and change it to `RESERVED`. Given an available unit that has not been reserved for the selected operation, when transfusion is attempted, then it is refused. The reservation acts as the safety gate before the unit can become `TRANSFUSED`.
6. **A unit event history is append-only.** Given a unit with existing events, when a new handling event is recorded, then prior events remain unchanged and the history is chronological.
7. **The mock X-Road failure does not change local allocation.** Given a mock service failure, when central confirmation is requested, then the endpoint answers 502 and local allocation and unit status remain unchanged.
8. **A past donation can be corrected.** Given a past accepted donation with a unit still available and no allocation, when the date and volume are corrected, then the donation is updated and the existing unit and event history remain usable.
9. **An accepted donation cannot be marked rejected after it is in use.** Given an accepted donation whose unit is reserved or transfused, when staff try to change the result to `REJECTED`, then the correction is refused with 409 and the unit state remains unchanged.
10. **Presenter settings control shelf life and volume limits.** Given settings with a 30-day shelf life and range 350–600 mL, when a 500 mL donation is accepted, then expiry is donation date + 30 days.
11. **A below-minimum collection is traceable and starts cooldown.** Given a 350 mL donation with minimum 400 mL, when recorded, then result is `LOW_VOLUME`, its unit is `DISCARDED`, and another donation is blocked until the 90-day cooldown ends.
12. **Recent-donation detection warns independently of cooldown.** Given a donor whose configured cooldown has elapsed but whose donation remains inside a longer warning window, when a new donation is recorded, then the prior donation is returned for warning and the new donation is accepted.
13. **Quarantine prevents use and releases an operation reservation.** Given a reserved unit with a condition concern, when it is quarantined, then it cannot be allocated, its reservation is released, and its identifier/history remain; the related operation and compatible replacements can be identified.
14. **Pending disposal can be corrected while unexpired.** Given a unit pending disposal in error and not physically disposed, when restored before expiry, its identifier becomes available and both events remain in history; confirmed physical discard is irreversible.
15. **Completing an operation returns unused reserved units.** Given five units reserved and three reported transfused, when the operation is completed, then three units become `TRANSFUSED` and two unexpired units become `AVAILABLE` with their original identifiers and history.
16. **Advancing simulated time moves expired units to pending disposal.** Given an available unit, when presenter time advances to or beyond its expiry date, then it becomes `TO_BE_DISCARDED` with an `EXPIRED` event and cannot be allocated or restored while expired.
17. **Donor list includes donation and cooldown status.** Given a donor with an accepted donation today, when presenter time advances 30 days and donors are listed, then the donor shows today's last donation date and 60 cooldown days remaining under the default 90-day policy.
18. **Every accepted donation attempt starts cooldown.** Given an accepted 450 mL donation, when another donation is attempted before 90 simulated days have elapsed, then it is refused; once the cooldown ends, a new attempt can be recorded.
19. **Operations sort by descending signed day offset.** Given the presentation schedule offsets, when operations are listed, then the offsets are `+5, +5, +2, +2, +1, 0, 0, 0, -1, -2, -2, -2, -2, -5, -5`, placing today in the middle.
20. **Four surgery rooms are selectable and operation identity stays immutable.** Given a planned operation, when staff change its room, time and required count, then the changes are saved; attempts to lower the count below active reservations are refused, and operation code/requested type cannot be changed through the update contract.
21. **A future operation cannot be completed early.** Given an operation scheduled after simulated today, when closeout is attempted, then it is refused; staff can reschedule the time slot to today/past or cancel.
22. **Cancelling an operation releases its reserved units.** Given a planned operation with active reservations, when cancelled, then the operation shows `CANCELLED`, unexpired units return to `AVAILABLE`, and expired units move to `TO_BE_DISCARDED` with history retained.
23. **Completed operations report schedule variance.** Given an operation with an immutable original schedule, when completed before, on, or after that date using simulated time, then it reports `EXPEDITED`, `ON_TIME`, or `DELAYED` respectively; a cancelled operation reports `CANCELLED`.
24. **Expired stock enters pending disposal and cannot be restored while expired.** Given a quarantined or available unit, when simulated time reaches expiry, then its status is `TO_BE_DISCARDED`; restore is refused and not offered until its expiry date is again in the future.
25. **Inventory is ordered by operational usefulness.** Given units in multiple states, when inventory is displayed, then available units come first, reserved units second, actionable/quarantined states next, and transfused/discarded/expired units at the bottom.
26. **Only planned operations show actionable unit shortages.** Given a completed or cancelled operation, no shortage indicator or allocation control is shown. Planned operations show one black-bordered box per required unit: allocations are filled with their expiry band on the planned date and shortages remain empty.
27. **Blood types use familiar display labels without changing wire codes.** Given any of the eight canonical blood-type codes, when it is displayed in a screen or option, then its label is `O+`, `O-`, `AB+`, `AB-`, `A+`, `A-`, `B+`, or `B-` as appropriate; requests and stored values remain canonical codes.
28. **A planned past operation keeps its allocation indicators.** Given a planned operation whose original schedule has passed and which is classified as delayed, when the operation list is displayed, then its required-unit boxes reflect active reservations just like future planned operations; only completion or cancellation hides them.
29. **The demo includes donors ready to donate.** Given each of two fictional donors without previous attempts in the BLOOD.02 presentation fixture, when donors are listed, then cooldown remaining is zero and a new valid donation can be recorded immediately.
30. **Swagger documents only the Blood Bank API.** When Swagger UI/OpenAPI is generated, then it includes `/api/bloodbank/**` endpoints and their needed schemas but not animal routes, `AnimalQueryParams`, animal data models, or registry/database internals.
31. **Compose starts the whole local application.** Given Docker Compose and a configured package-read token for image build, when the user runs `docker compose up --build`, then a persistent PostgreSQL service and a single application service start; the application service serves both the Blood Bank UI and API on one local port.

32. **Expiration-aware allocation and delay.** Allocation rejects expiry on or before the procedure date. A confirmed reschedule releases each now-invalid reservation atomically, records events, and displays a shortage; eligible replacement options are compatible, available, and unexpired on the new date.
33. **Shelf-life display bands.** With 42 days configured, remaining days 1–11 are red, 12–22 orange, 23–32 yellow, and 33–42 green; zero is expired. Inventory uses simulated today and allocations use scheduled date. Other shelf lives distribute remainder to red first, then orange, yellow, green.
34. **Voiding preserves history.** A confirmed void hides the donation and its unit from normal lists without erasing history or affecting cooldown; reserved, physically discarded, or transfused units cannot be voided.
35. **External donor dates affect cooldown.** Edit the name and external date without changing donor identity; future external dates fail, and the later of local and external dates determines last donation and cooldown.
36. **Physical disposal requires irreversible confirmation.** The UI warns before confirming disposal; the API refuses restoration after confirmed disposal.

All business and system acceptance criteria should have automated verification where practical; the user-facing Docker startup instructions must be tested against a clean database.
