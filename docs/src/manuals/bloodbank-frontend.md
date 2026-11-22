# Blood Bank frontend

The frontend is React, TypeScript and Vite. Its screens are under `frontend/src/pages/bloodbank/`, with HTTP calls and wire types in `frontend/src/api-bloodbank.ts`. The Compose image builds the frontend and packages its static files into the Spring Boot application image, so UI and API share the same origin and one published application port.

## Screens

- `/bloodbank/operations` — surgery-room schedule, simulated-day offsets, lifecycle/timing status and unit allocation boxes. Only planned operations show unit indicators; a planned operation remains actionable after its schedule date passes.
- `/bloodbank/units` — status-ordered inventory and handling actions.
- `/bloodbank/donations` and `/bloodbank/donors` — donation history and a searchable Helex `ResourceList` of fictional donors, with selection details and a create action.
- `/bloodbank/donors/{id}` — Helex `ResourceForm` donor record: view, edit name/external date, and confirmed retirement.
- `/bloodbank/settings` — local presenter limits and simulated clock.

Blood types are displayed as `O+`, `O-`, `AB+`, `AB-`, `A+`, `A-`, `B+`, `B-`; requests still use canonical codes such as `O_POS`.

Accepted unexpired donations start in quarantine; staff explicitly release a unit after testing. Confirmed physical disposal is irreversible. Donation edit offers an audited void for eligible mistakes, not permanent deletion. Donor edit supports a name correction and an external last-donation date. Retiring a donor preserves their history and prevents new donations; entering the retired donor's code during registration offers reactivation of the original record and its cooldown.

Inventory shows days remaining from simulated today. For the default 40-day shelf life, 1–10 days are red, 11–20 orange, 21–30 yellow, and 31–40 green; zero or fewer is expired. Operations use the same bands calculated for the scheduled date. Procedure dates and times are entered and shown in UTC; operation-day comparisons use the UTC calendar date. A reschedule that invalidates allocations warns, releases those reservations when saved, and leaves shortages; available compatible replacements can be allocated explicitly afterward. Swaps with other procedures are not automated.

Operation assignment options show only compatible blood types; a separate dropdown removes an assigned unit while preserving its history. The mock central-authority action displays the actual fictional confirmation and availability response, not real stock information. Settings control a shared page size for every Blood Bank table. The large red reset button is for the local demo only and explicitly warns before permanently deleting all Blood Bank records, including user-entered records and histories. Other settings and the simulated date are retained; shelf life resets to 40 days.

## Verify frontend changes

From `frontend/`, run `npm test` for presentation helper tests and `npm run build` for TypeScript checking plus the production Vite bundle. The build emits a known large-chunk advisory; it does not fail the build.

For source-only development, `scripts/run-frontend.ps1` starts Vite on port 18640 and proxies `/api` to the backend on port 18440. For the complete packaged app, follow the [Compose deployment manual](compose-deployment.md).
