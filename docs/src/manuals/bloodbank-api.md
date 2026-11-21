# Blood Bank API

The API is implemented in `ee.taltech.ite4120.bloodbank.api.BloodBankController` and documented from the running backend by springdoc. The specification's [API table](../specifications/BLOOD.01-blood-bank.md#api) is the endpoint reference. Swagger UI is at `http://localhost:18440/swagger-ui.html`; OpenAPI JSON is at `/v3/api-docs`.

## Documented surface

Swagger includes only `/api/bloodbank/**` endpoints and schemas needed by those endpoints. The Animals starter endpoints, `AnimalQueryParams`, owner-registry endpoints, and non-API database models are intentionally excluded. This filter affects the generated contract, not application/database startup.

The contract includes donation and donor management, unit inventory and handling events, operation scheduling/allocation/closeout, presenter settings and the mock central-authority confirmation. Business identifiers and blood-type codes remain strings/canonical codes.

## Authentication and errors

Local mode uses mock bearer authentication. In Swagger, click **Authorize** and enter any non-empty mock username. Every business API failure uses RFC 9457 `application/problem+json`; validation failures are 400, invalid current state is 409, missing records are 404, and mock central-authority failures are 502.

The API is fictional and local-only; the Swagger page is a generated development contract, not a production security boundary.
