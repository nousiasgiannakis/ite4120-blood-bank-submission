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

## Data model

| Table | Field | Type | Rules |
| --- | --- | --- | --- |
| `bloodbank.blood_type` | `code` PK | text | reference list: O_NEG, O_POS, A_NEG, A_POS, B_NEG, B_POS, AB_NEG, AB_POS |
| | `name` | text | display name |
| `bloodbank.donor` | `id` PK | bigint | from `core.seq_id` |
| | `donor_code` | text | required; unique among active rows |
| | `display_name` | text | required, ≤255; fictional name only |
| | `blood_type_code` | text | required; FK → blood_type |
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
| | `status` | text | `AVAILABLE`, `RESERVED`, `TRANSFUSED`, `QUARANTINED`, `TO_BE_DISCARDED`, `DISCARDED`, or `EXPIRED` |
| | `expires_on` | date | calculated from donation date plus configurable shelf-life days |
| | `sys_*` | — | platform columns, trigger-managed |
| `bloodbank.operation` | `id` PK | bigint | from `core.seq_id` |
| | `operation_code` | text | required; unique among active rows |
| | `hospital_name` | text | required, ≤255 |
| | `scheduled_at` | timestamp | required; must not be in the past when created |
| | `requested_blood_type_code` | text | required; FK → blood_type |
| | `required_units` | integer | required; 1–10 inclusive |
| | `status` | text | `PLANNED`, `COMPLETED`, or `CANCELLED` |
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

The presenter can update local settings from a Blood-bank settings screen. Settings are persisted in a local JSON file (`backend/config/bloodbank-local-config.json` by default), excluded from version control, and take effect immediately without restarting the application. A checked-in example file documents defaults.

| Setting | Default | Effect |
| --- | --- | --- |
| `shelfLifeDays` | 42 | Added to donation date to calculate unit expiry |
| `minimumDonationMl` | 400 | Smaller positive collections are recorded as `LOW_VOLUME` and create a non-allocatable discarded unit for traceability |
| `maximumDonationMl` | 550 | Collections above this value are rejected as invalid input |
| `cooldownDays` | 90 | Blocks a new attempt after any recorded donation attempt, including accepted, rejected and low-volume results, until this many simulated days have elapsed |
| `recentDonationWarningDays` | 90 | Shows prior donation records as a duplicate-entry warning; the warning itself does not block a new attempt after cooldown ends |
| `simulatedDate` | Current date on first start | Presenter-controlled date used for donation validation, donor cooldowns, expiry and operation scheduling; advancing it triggers expiry processing |

The settings endpoint validates minimum ≤ maximum, positive shelf-life/cooldown/warning values, and a simulated date. The presenter can advance or reset the simulated clock. Clock changes are recorded in the system event stream when they cause unit expiry; they do not change the computer's actual date.

## Donation correction and unit handling rules

- A donation employee may edit donation date, volume and result; donor and donation identity remain immutable.
- Donation date cannot be after simulated today. Every recorded donation attempt starts the configured donor cooldown, regardless of result or volume. A positive volume below the configured minimum is retained as `LOW_VOLUME` and creates a unit with `DISCARDED` status; a volume over the configured maximum is refused and is not recorded. A new donation attempt during cooldown is refused.
- Creating another donation for a donor with a record inside the warning window returns the matching records for a UI warning and edit/new choice. The warning itself is not a block; the independent cooldown after any recorded attempt may still prevent a new attempt.
- Changing a normal accepted donation to rejected is allowed only while its unit is available and unallocated; a discard event is appended. A reserved or transfused unit cannot be rejected through donation correction.
- A unit with a condition concern can be moved to `QUARANTINED` / `TO_BE_DISCARDED` while staff decide, including while it is reserved for a future operation. It cannot be allocated. Confirmed disposal becomes `DISCARDED`. If it had a future-operation reservation, the reservation is released and the UI warns that the unit was scheduled for a patient of the operation's requested blood type on its scheduled date, then prompts staff to replace it with a compatible available unit or shows the resulting shortage.
- A mistaken discard may be corrected to `AVAILABLE` only if the unit has not expired according to simulated time. The old discard event remains; a restoration event is appended. This is only for a record correction before physical disposal, never for a unit actually destroyed or transfused.
- Completing an operation records which reserved units were transfused. Unused units are returned to `AVAILABLE` when unexpired; expired units become `EXPIRED`. Unit identifiers and prior allocations/events remain in history.
- Every event is append-only. User corrections add events; they do not erase or rewrite handling history.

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
| `GET /api/bloodbank/donors` | list fictional donors with last recorded donation date and days remaining in cooldown after any recorded donation attempt | — |
| `POST /api/bloodbank/donors` | register a fictional donor | 400 validation · 409 duplicate code |
| `GET /api/bloodbank/donations` | list donation records | — |
| `POST /api/bloodbank/donations` | record donation; apply cooldown after any recorded attempt and low-volume policy | 400 · 404 · 409 cooldown |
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
| `POST /api/bloodbank/operations` | schedule a fictional operation | 400 · 409 duplicate code |
| `GET /api/bloodbank/operations` | paged list/search by date and status | — |
| `POST /api/bloodbank/operations/{id}/allocations` | allocate an available compatible unit | 400 incompatible or invalid state · 409 unit already allocated · 404 |
| `POST /api/bloodbank/operations/{id}/central-confirmation` | call the mock X-Road allocation service | 502 mock X-Road unavailable · 404 |
| `POST /api/bloodbank/units/{id}/transfuse` | mark an allocated unit as transfused for an operation | 400 · 404 · 409 |
| `GET /api/bloodbank/units/{id}/events` | read-only vein-to-vein handling history | 404 |

Every error is `application/problem+json`. All endpoints require mock authentication in local mode. The API contract is visible at `/swagger-ui.html`.

## X-Road interoperability

The mock service accepts a request containing the operation code, requested blood type and requested unit count. It returns a simple confirmation with a confirmation code and an availability status. The result is stored or surfaced as mock central-authority confirmation, but it is not the sole source of truth for the local unit allocation.

If the mock service is unavailable or returns an invalid answer, the endpoint returns 502. Existing local allocation and unit status remain unchanged; no success response or silent fallback is allowed.

## UI

| Screen | Element | Component | Rules |
| --- | --- | --- | --- |
| Blood units `/bloodbank/units` | table | `ResourceList` | columns: unit code link, blood type, status, expires on; filters for blood type/status; quarantine available or reserved units, warning and prompting replacement for a reservation |
| Unit page `/bloodbank/units/{id}` | view / edit | `ResourceForm` + `useDataController` | unit details, donation, allocation and event history |
| Unit history | list | existing table/list component | chronological events for donation, availability, reservation, transfusion, expiration or discard |
| Operations `/bloodbank/operations` | table | `ResourceList` | columns: operation code, hospital, scheduled time, requested blood type, required units, status; action is labelled “Complete operation” |
| Schedule operation | form | `ResourceForm` | operation code, hospital, scheduled date/time, requested blood type, required unit count |
| Allocate units | action/form | existing antd or `@helex/ui` controls | choose compatible available unit; show 400/409 problem text; confirm central authority through mock X-Road |
| Settings `/bloodbank/settings` | settings form and simulated clock | existing antd inputs/buttons | edit expiry, minimum/maximum volume, cooldown and warning window; advance/reset simulated date; changes apply immediately |
| Operation completion | action/form | existing antd controls | select units actually transfused; return remaining unexpired reserved units and show shortages |
| Donations `/bloodbank/donations` | table | `ResourceList` | columns: date, donor code/name, volume, result; create and edit actions |
| Donors `/bloodbank/donors` | table | `ResourceList` | include last recorded donation date and days remaining until cooldown ends |
| Record or edit donation | form | `ResourceForm` | fictional donor in create mode; date, volume and result in edit mode; donor cannot be changed; preserve existing unit if it is reserved or transfused |

The UI does not store or display real personal identifiers. Donor names are explicitly fictional demonstration data. Every blood-bank screen displays the configured simulated current date in a fixed footer at the bottom right so presenters can see the active application date.

## Business tests

1. **A rejected donation attempt creates no unit and starts cooldown.** Given a rejected attempt for a known fictional donor, when it is recorded, then it is saved with `REJECTED`, no unit is created, and another attempt is blocked until cooldown ends.
2. **An accepted donation creates exactly one available unit.** Given an accepted donation, when it is recorded, then exactly one unit is created in `AVAILABLE` status and a `DONATED` event is added.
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
14. **A mistaken discard can be restored while unexpired.** Given a unit marked discarded in error and not physically disposed, when corrected before expiry, then its same identifier becomes available and both discard and restoration events remain in history.
15. **Completing an operation returns unused reserved units.** Given five units reserved and three reported transfused, when the operation is completed, then three units become `TRANSFUSED` and two unexpired units become `AVAILABLE` with their original identifiers and history.
16. **Advancing simulated time expires units.** Given an available unit, when presenter time advances beyond its expiry date, then it becomes `EXPIRED` and an expiry event is appended.
17. **Donor list includes donation and cooldown status.** Given a donor with an accepted donation today, when presenter time advances 30 days and donors are listed, then the donor shows today's last donation date and 60 cooldown days remaining under the default 90-day policy.
18. **Every accepted donation attempt starts cooldown.** Given an accepted 450 mL donation, when another donation is attempted before 90 simulated days have elapsed, then it is refused; once the cooldown ends, a new attempt can be recorded.

All eighteen business tests should be implemented as passing automated tests.
