# BLOOD.03 - Course-template alignment

> State: **Confirmed**. Extends BLOOD.01 and BLOOD.02; where rules conflict, this specification takes precedence.

## Goal and scope

Bring the fictional Blood Bank closer to the lecturer's published Animals example and manuals, while preserving the existing presentation workflows, data, safety checks, settings, and local reset. This does not claim clinical suitability or a live X-Road connection. The lecturer's example uses an HTTP call to an imitated registry locally and a separate X-Road transport skeleton.

## Mock interoperability

- Retain the central-authority adapter boundary. The local adapter sends an actual HTTP/JSON request containing the operation code, requested blood type, and requested unit count to a local mock service endpoint. The mock endpoint is enabled only in the local demonstration environment and returns fictional availability and a confirmation code; it does not claim to verify real blood stock.
- Use distinct request/response wire records and a mapper. The adapter handles unavailable service, non-success HTTP responses, timeouts, malformed JSON, and missing or invalid required response values as failures. Preserve interrupt status when interrupted. Do not silently substitute success or alter local allocations.
- Provide an X-Road transport adapter shaped like the lecturer's forge-xroad example, configurable separately from the local mock. Without a configured security server it must fail clearly; it is not presented as a verified live integration. Do not transmit real patient or donor information.
- The operation action displays the actual returned confirmation code and availability status. On failure it displays the problem detail and leaves allocation data unchanged.

## Helex views and safe donor lifecycle

- Provide a Blood Bank donor list using `@helex/ui` `ResourceList`, with search, an action to create a fictional donor, a selected-record detail panel, and a donor-code link to a record page. Respect the shared rows-per-page setting. Existing Blood Bank workflows and navigation remain usable.
- Provide a donor record page using `ResourceForm` and `useDataController`, with view, edit, and retire actions. Only display name and external last-donation date are editable; donor code and blood type remain immutable. The existing cooldown rule and date validation remain in force.
- Confirmed soft retirement works even when a donor has previous attempts. Retirement must not delete the donor, donations, units, allocations or events, or prevent historic records from being displayed and handled; it must prevent new donations for that retired donor. Reactivation restores the original donor and its cooldown history rather than bypassing it. The local demo reset remains the sole explicitly destructive exception.
- Donor codes cannot be reused, even after retirement. When staff try to register an existing retired code, offer to reactivate that original record after confirmation, not create another donor. Active-code conflicts remain explicit errors. Handle unexpected existing ambiguous duplicate codes as an explicit conflict rather than silently selecting or merging records.
- List and record pages show errors from the API and do not claim a save or retirement succeeded when it failed. Preserve create, donation, inventory, and operation workflows, including filters, expiry colours, shared pagination, and demonstration reset. Align other Blood Bank list and record surfaces with the course components where practical without losing their current functions.

## API and documentation

- Provide donor create, read-one, list, update, soft-retire and reactivation endpoints; creation returns 201 and a usable Location, retirement returns 204, invalid requests use `application/problem+json`, and missing/inactive donors return explicit errors where appropriate. Reactivation is explicit and preserves identity, history and cooldown. Do not expose application-managed writes to trigger-owned audit columns.
- Align business-list APIs with the course platform's `limit`, `offset`, `sort`, and `{ data, meta }` query/result contract, with explicit supported sorting, validation, stable ordering, and consistent count/filtering. Adapt all affected frontend consumers, including selectors and history views, so no records silently disappear. Reference-data endpoints may remain simple lists. Document any necessary compatibility or staged migration rather than claiming an unimplemented contract.
- Update the confirmed user story, specifications, API/frontend manuals and presentation guide to match the delivered behaviour, including the mock's limitations and safe donor retirement. Do not edit released Liquibase changesets; append any required migration.

## Business and integration acceptance tests

1. A local confirmation reaches a mock HTTP endpoint with the correct operation, blood type and count; its actual response reaches the API and UI. Invalid responses and unavailable or non-success services return an explicit error and leave local allocations unchanged.
2. The X-Road adapter uses the example's transport boundary, fails promptly and clearly without a reachable server, and never reports a fictional response as a live success.
3. An eligible donor can be created, found through search and pagination, viewed, and edited only in the allowed fields. Invalid dates and values are refused. Sorting, limits, offsets and metadata reflect the same filtered records; invalid paging or sorting returns a problem response.
4. A donor, including one with previous or voided attempts, can be retired after confirmation. Existing donations, units, history and allocations remain accessible and unchanged; the retired donor cannot be selected or used to create a new donation. Concurrent retirement and donation must not admit a donation after retirement.
5. A duplicate retired code prompts to reactivate the original donor, never create a second record. Reactivation preserves the original identity, cooldown and history. Concurrent creates and reactivations cannot silently create duplicate codes; ambiguous pre-existing duplicates return an explicit conflict.
6. Existing donation, expiry, quarantine, allocation, operation, reset, settings and shared-page-size tests continue to pass. Browser checks cover the Helex list, detail, create/edit/retire, confirmation, mock success and failure, and the existing presentation walkthrough.
