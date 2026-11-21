# Blood Bank frontend

The frontend is React, TypeScript and Vite. Its screens are under `frontend/src/pages/bloodbank/`, with HTTP calls and wire types in `frontend/src/api-bloodbank.ts`. The Compose image builds the frontend and packages its static files into the Spring Boot application image, so UI and API share the same origin and one published application port.

## Screens

- `/bloodbank/operations` — surgery-room schedule, simulated-day offsets, lifecycle/timing status and unit allocation boxes. Only planned operations show unit indicators; a planned operation remains actionable after its schedule date passes.
- `/bloodbank/units` — status-ordered inventory and handling actions.
- `/bloodbank/donations` and `/bloodbank/donors` — donation history, fictional donors and cooldown values.
- `/bloodbank/settings` — local presenter limits and simulated clock.

Blood types are displayed as `O+`, `O-`, `AB+`, `AB-`, `A+`, `A-`, `B+`, `B-`; requests still use canonical codes such as `O_POS`.

## Verify frontend changes

From `frontend/`, run `npm test` for presentation helper tests and `npm run build` for TypeScript checking plus the production Vite bundle. The build emits a known large-chunk advisory; it does not fail the build.

For source-only development, `scripts/run-frontend.ps1` starts Vite on port 18640 and proxies `/api` to the backend on port 18440. For the complete packaged app, follow the [Compose deployment manual](compose-deployment.md).
