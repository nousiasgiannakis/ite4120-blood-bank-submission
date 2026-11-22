# Blood Bank API

The API is implemented in `ee.taltech.ite4120.bloodbank.api.BloodBankController` and documented from the running backend by springdoc. The specification's [API table](../specifications/BLOOD.01-blood-bank.md#api) is the endpoint reference. Swagger UI is at `http://localhost:18440/swagger-ui.html`; OpenAPI JSON is at `/v3/api-docs`.

## Documented surface

Swagger includes only `/api/bloodbank/**` endpoints and schemas needed by those endpoints. The Animals starter endpoints, `AnimalQueryParams`, owner-registry endpoints, and non-API database models are intentionally excluded. This filter affects the generated contract, not application/database startup.

The contract includes donation and donor management, unit inventory and handling events, operation scheduling/allocation/closeout, presenter settings and the mock central-authority confirmation. Business identifiers and blood-type codes remain strings/canonical codes.

In the local profile, central confirmation normally makes an HTTP/JSON request to the application's fictional mock service and returns its confirmation code and availability. Unreachable or invalid responses are reported as errors without changing local allocations. This is not a check of real blood stock.

A separate teaching X-Road transport uses the course library. Set `bloodbank.central.mode=xroad` in the local profile to select it, and set `bloodbank.central.xroad.security-server-url` to a security server URL. Non-local, non-test profiles select this transport rather than the fictional mock. With no server configured, it fails explicitly. Its service identifiers and XML schema are fictional teaching stand-ins: they must be replaced with a real provider contract before any live integration, and no live connection has been verified.

Donor create, read, update, `DELETE /donors/{id}` (retire) and `POST /donors/{id}/reactivate` preserve the original donor and history. `GET /donors/by-code?code=...` includes retired records and reports ambiguous duplicates as conflicts. Codes are not reused. Donor lists default to active records; `includeRetired=true` is for historical displays, not donation selection.

Donors, donations, units, operations, recent donations, allocations and unit events return `{data, meta: {total, limit, offset}}`; `limit` is 1–100, default 50, and offset is non-negative. A leading `-` reverses a supported sort. Sort keys: donors `donorCode`, `displayName`, `bloodTypeCode`; donations `donatedOn`, `id`; units `unitCode`, `expiresOn`, `id`; operations `operationCode`, `scheduledAt`, `id`; allocations `unitCode`, `id`; events `occurredAt`, `id`. Donors support `textContains`, units support `bloodTypeCode` and `status`. Invalid paging, sort and unit filters are errors. Existing clients expecting arrays must update to consume pages. The frontend fetches all pages for its local tables and selectors and reports inconsistent pages; donor paging runs in SQL, while the other lists currently materialize and sort their existing result sets before slicing, so they are intended for this small teaching demo, not large datasets.

New unexpired accepted units require quarantine release before allocation. Allocations require expiry strictly after the procedure date. Rescheduling releases reservations that no longer meet that rule, preserving event history and showing a shortage. Physical discard cannot be reversed. Donation voids retain audit history and are rejected for reserved, physically discarded, or transfused units. Donor updates accept a name and optional external last-donation date; the later of that and local non-voided history determines cooldown.

`POST /api/bloodbank/operations/{operationId}/allocations/{unitId}/release` releases one active reservation. `POST /api/bloodbank/settings/demo/reset` exists only in the local profile and irreversibly replaces all Blood Bank business data and history with the demonstration fixture, atomically setting shelf life to 40 days while retaining other settings. Shared `rowsPerPage` is configurable from 1 to 100.

## Authentication and errors

Local mode uses mock bearer authentication. In Swagger, click **Authorize** and enter any non-empty mock username. Every business API failure uses RFC 9457 `application/problem+json`; validation failures are 400, invalid current state is 409, missing records are 404, and mock central-authority failures are 502.

The API is fictional and local-only; the Swagger page is a generated development contract, not a production security boundary.
