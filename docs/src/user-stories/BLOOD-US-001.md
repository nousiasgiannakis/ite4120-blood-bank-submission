# BLOOD-US-001 · Track donations and blood allocation

> **BLOOD-US-001** · state **Confirmed** · traces to [BLOOD.01](../specifications/BLOOD.01-blood-bank.md)

**As** a blood-bank employee
**I want** to record donations, manage blood units, allocate units to operations, and view each unit's handling history
**so that** staff can support safe local blood handling from donation to transfusion while the central authority has a clear view of availability and allocation.

## Primary users

- Donation employees record donors and donation events.
- Scheduling doctors or hospital staff create planned operations and request compatible blood units.
- Central blood-bank staff allocate units, inspect inventory, and review vein-to-vein trace history.
- Donors are not expected to use the application in this course scope.

## Context

The system contains only fictional, locally stored information. It does not connect to a live donor registry or hospital system. The X-Road requirement is represented by a course mock that provides an allocation/availability result and a clear failure response.

## Acceptance criteria

- A donation employee can register a fictional donor and record a blood donation.
- A donation employee can correct past donation details entered with an obvious mistake, subject to the unit lifecycle rules.
- A blood unit is created for every accepted donation and receives a unique human-readable unit code.
- The unit's blood type, status, donation, allocation and transfusion events are visible through an audit trail.
- A scheduling doctor or staff member can register an operation with a planned date, one of four selectable surgery rooms, requested blood type and required units.
- Planned operations can change schedule, surgery room and required unit count, but not operation code or requested blood type; required units cannot be reduced below active reservations.
- Operations show signed days relative to the simulated current date and are sorted future-to-past so today's procedures appear between future and past; today's rows are subtly highlighted.
- A future operation cannot be completed early. Staff must reschedule its time slot to today/past or cancel it; cancellation releases reservations safely.
- Completed operations report whether they were on time, delayed or expedited relative to the original schedule; cancelled operations remain clearly labelled cancelled.
- The central blood-bank authority can allocate compatible active units to an operation and cannot allocate the same unit twice.
- Allocation shows or requires a blood-type compatibility decision; incompatible allocation is refused.
- A unit can move through the states `AVAILABLE`, `RESERVED`, `TRANSFUSED`, `QUARANTINED`, `TO_BE_DISCARDED`, or `DISCARDED`; expiry moves stock to `TO_BE_DISCARDED` with an `EXPIRED` history event, and restoration is refused/hidden whenever it would remain expired. Handling events retain the same unit code.
- Inventory is ordered with available units first, then reserved, other actionable units, and transfused/discarded/expired stock last.
- Presenter-configurable expiry, donation volume limits, cooldown after every recorded donation attempt (including rejected attempts), and duplicate-entry warning are applied using a simulated date that can be advanced or reset locally.
- Operation closeout records the units actually transfused and returns remaining unexpired reservations to inventory.
- Search and reporting show units by blood type and status, and operations by date and status.
- Obvious invalid input is refused with validation or conflict messages in `application/problem+json`.
- A local mock X-Road service supplies central availability/allocation confirmation; its failure is visible and does not silently overwrite local allocation data.
- Planned past-dated operations retain their unit allocation boxes; completed and cancelled operations do not show shortage indicators.
- Two fictional donors with old donation attempts show zero cooldown and can immediately be selected for a new valid donation.
- Swagger contains only the Blood Bank API and schemas, not the Animals starter API or internal database types.
- One Docker Compose command starts the combined UI/API and PostgreSQL services with persistent data.
