# FactoryOps Backend

Spring Boot backend for multi-tenant industrial maintenance operations. Organizations own their users, machines, incidents, inventory, technicians, and work orders. Protected requests derive the organization from the authenticated account; clients do not choose an organization ID for these operations.

## Requirements and configuration

- Java 21
- Maven
- PostgreSQL

Configure `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` in the environment or the local `.env` file. `JWT_SECRET` must be Base64-encoded key material suitable for the configured HMAC algorithm. `JWT_EXPIRATION_MS` is optional and defaults to 3,600,000 ms.

The application uses `spring.jpa.hibernate.ddl-auto=validate`. Apply database migrations before starting it. This repository currently has no migration scripts; the database must contain every mapped table and constraint for the implemented phases.

Run the application with `./mvnw spring-boot:run` (Windows: `mvnw.cmd spring-boot:run`). Run unit tests with `./mvnw test` (Windows: `mvnw.cmd test`).

## API documentation

With the application running, Swagger UI is at `/swagger-ui.html` and the generated OpenAPI document is at `/v3/api-docs`. Swagger UI supports the JWT bearer token returned by login. OpenAPI and Swagger routes are permitted by Spring Security; business endpoints remain authenticated.

## Main endpoints

| Area | Endpoints |
| --- | --- |
| Registration and auth | `POST /api/v1/organizations/register`; `POST /api/v1/auth/login`, `/refresh`, `/logout` |
| Organization | `GET/PATCH /api/v1/organizations/me`; `GET/POST /api/v1/organizations/me/employees` |
| Machines | `GET/POST /api/v1/machines`; `GET/PUT /api/v1/machines/{machineId}`; `PUT /api/v1/machines/{machineId}/operating-limits` |
| Sensors | `POST/GET /api/v1/machines/{machineId}/sensor-readings` |
| Incidents | `GET /api/v1/incidents`; `GET /api/v1/incidents/{incidentId}`; `PATCH /api/v1/incidents/{incidentId}/status`; `GET /api/v1/machines/{machineId}/incidents` |
| Technicians | `GET/POST /api/v1/technicians`; `GET /api/v1/technicians/available`; `PUT /api/v1/technicians/{technicianId}`; `PATCH /api/v1/technicians/{technicianId}/availability` |
| Maintenance | `POST /api/v1/maintenance-records`; `GET /api/v1/machines/{machineId}/maintenance-records` |
| Inventory | `GET/POST /api/v1/inventory-items`; `GET /api/v1/inventory-items/available`; `GET/PUT /api/v1/inventory-items/{itemId}`; stock transactions and availability are nested under the item |
| Work orders | `GET/POST /api/v1/work-orders`; detail, approval, assignment, and status actions are nested under `/api/v1/work-orders/{workOrderId}`; filter by incident or machine using `/api/v1/incidents/{incidentId}/work-orders` and `/api/v1/machines/{machineId}/work-orders` |

List endpoints return Spring Data pages and accept `page`, `size`, and `sort`. Maximum page size is 100. All resource reads and writes are scoped to the authenticated user’s organization. Organization and user creation are the only public business endpoints.

## Workflow notes

- Registering an organization creates its OWNER account. Organization employees are assigned an organization role by an owner or admin.
- A technician profile is created for an existing employee whose role is `TECHNICIAN` in that organization.
- Sensor readings are checked against configured limits. Consecutive abnormalities reuse an active incident, and criticality can escalate.
- A diagnosed incident can have one active proposed work order. Managers approve or reject it, then assign an available technician.
- Starting a work order issues its required inventory quantities and writes linked inventory transaction records in the same transaction. Insufficient stock rolls back the start. Completing or cancelling an order releases the technician.
- Inventory receipts and issues are also recorded in an append-only transaction history. Quantities cannot become negative.

## Incident event integration

When sensor anomaly detection creates an incident, Spring publishes a versioned `IncidentCreatedEvent` to RabbitMQ after the database transaction commits. The Python worker validates and logs the event, with delayed retries, a dead letter queue, and SQLite-backed duplicate protection. See the repository root `RABBITMQ.md` for local setup and the end-to-end flow. AI diagnosis is outside this phase.

## Tests

The current tests are focused service unit tests for sensor anomaly detection and deduplication, incident transition authorization/history, and inventory stock transaction rules. They use mocks and do not require a running PostgreSQL instance. Repository/query behavior and full HTTP integration still require database-backed integration tests.
