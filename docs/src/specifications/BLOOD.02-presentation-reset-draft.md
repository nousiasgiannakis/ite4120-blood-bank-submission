# BLOOD.02 - Presentation controls and demo reset

> State: **Confirmed**. Extends `BLOOD.01`; where rules conflict, this specification takes precedence.

## Requested behavior

1. On a planned operation, staff can select an existing reservation and remove it. The unit is released using the same expiry rules as operation cancellation; allocation and handling history remain intact. Removal is validated on the server and reflected in the shortage indicator.
2. Assignment dropdowns show only blood-type-compatible units. Existing availability, expiry, quarantine, and double-allocation protections remain in force.
3. The default configurable shelf life becomes 40 days; on reset the saved shelf-life setting is set to 40 and all restored demo unit expiry dates are donation date plus 40 days. Future donations use the configured value; users may still change it. Other settings and the simulated date are retained. The initial requested reset replaces existing records rather than silently recalculating retained unit dates.
4. Presenters configure one shared rows-per-page setting applying to all Blood Bank tables; default 10, persisted and validated between 1 and 100. Existing settings files lacking this field upgrade to 10 without losing their other values.
5. Replace the existing fictional demo fixture with the smallest practical set that demonstrates the application's important workflows. Provide a Markdown presentation guide that identifies records, steps, expected results, and how to restore the demonstration.
6. Provide a prominent red reset button that restores the agreed initial demo state. On confirmation, delete all Blood Bank business records including user-created donors, donations, units, operations, allocations and histories, then seed a repeatable minimal fixture relative to the retained simulated date. Preserve reference data, platform data and all settings except shelf life. Clearly warn that records and history are irrecoverably deleted. Cancel must do nothing. Restrict destructive reset to the local demonstration environment and avoid silently deleting unrelated platform data.
7. The standard fixture's donor, unit and operation codes do not contain `DEMO`. Existing business records are not automatically renamed or deleted. Include a planned operation scheduled yesterday with three compatible, unexpired units reserved. Completing it with two transfused returns the third to available inventory and records the history. Include one rejected attempt and one low-volume attempt, and vary accepted volumes within the retained limits where possible. If the retained minimum is 1 mL, the low-volume attempt is explicitly historical (recorded under an earlier higher minimum), since a positive volume below 1 is impossible. A fresh imported one-day shelf life uses donations today for the late operation so its units remain unexpired; the operation may be allocated after its scheduled date.

## Candidate presentation scenarios

- Create a donation for an eligible donor; show quarantine and release after testing, cooldown, and a low-volume or rejected attempt.
- Show inventory expiry bands and a physically discarded unit with history.
- Allocate a compatible unit, remove it, and show a shortage; show an incompatible type is unavailable.
- Delay an operation past a reservation's expiry, review replacements, and show the released reservation and shortage.
- Complete or cancel an operation and review transfusion or returned-unit history; demonstrate an eligible audited donation void and an external donor date.

Use the smallest data set that supports the scenarios without relying on fixed IDs that conflict with user-created records. Existing migrations remain immutable. Upgrades must not silently erase user-created data; the separately confirmed reset explicitly replaces all Blood Bank business records.

## Proposed acceptance tests

- Removing a reserved unit from a planned operation releases it or marks it pending disposal if expired, decreases its allocation count, and records the event. Invalid operation/unit pairs, terminal procedures, and concurrent changes return an explicit error without affecting other allocations.
- The selector includes compatible units and excludes incompatible units; backend compatibility and expiry validation remain enforced.
- A fresh configuration defaults to 40 days; changing settings does not silently rewrite an existing unit's expiration. Reset replaces existing units and seeds dates at 40 days.
- One shared table page size defaults to 10, can be changed through Settings, persists, applies to all Blood Bank tables, and is validated.
- Reset requires confirmation and deletes all Blood Bank business records, including user-entered records and histories, while retaining unrelated platform data. Cancel changes nothing. A successful reset restores a repeatable minimal fixture relative to the retained simulated date, preserves other settings and sets shelf life to 40; errors must not be reported as success or leave partial reset.
- Reset fixture codes contain no `DEMO`; the late operation is scheduled yesterday with three assigned unexpired compatible units. Closing with two transfusions returns the third to available inventory and records its return.
- The fixture includes one rejected donation without a unit and one low-volume donation with a discarded unit and history, plus multiple accepted volumes when limits permit. Retained unusual volume settings do not cause reset failure.
- The presentation guide can be followed from the reset state to demonstrate each scenario above.
