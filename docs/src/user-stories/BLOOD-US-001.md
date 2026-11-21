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
- A scheduling doctor or hospital staff member can register an operation with a planned date, hospital, and requested blood type and units.
- The central blood-bank authority can allocate compatible active units to an operation and cannot allocate the same unit twice.
- Allocation shows or requires a blood-type compatibility decision; incompatible allocation is refused.
- A unit can move through the states `AVAILABLE`, `RESERVED`, `TRANSFUSED`, `QUARANTINED`, `TO_BE_DISCARDED`, `DISCARDED`, or `EXPIRED`; handling events retain the same unit code.
- Presenter-configurable expiry, donation volume limits, cooldown after every recorded donation attempt (including rejected attempts), and duplicate-entry warning are applied using a simulated date that can be advanced or reset locally.
- Operation closeout records the units actually transfused and returns remaining unexpired reservations to inventory.
- Search and reporting show units by blood type and status, and operations by date and status.
- Obvious invalid input is refused with validation or conflict messages in `application/problem+json`.
- A local mock X-Road service supplies central availability/allocation confirmation; its failure is visible and does not silently overwrite local allocation data.
