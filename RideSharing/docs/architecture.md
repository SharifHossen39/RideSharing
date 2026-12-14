# RideSharing Software Architecture Document

**Status:** Final — implementation validation remains necessary  
**Source:** [Finalized PRD](prd.md)  
**Scope:** Assessment MVP; no application implementation is implied by this document.

## 1. Architecture overview and decisions

RideSharing is one Spring Boot process exposing JSON REST endpoints and using one PostgreSQL database. Organize code into customer, driver, and ride feature packages, with simple controller, service, and repository responsibilities inside each. This is a modular monolith by package boundaries, not independently deployed services. Controllers validate and translate HTTP; services enforce business rules and transactions; repositories persist and query; entities are not returned directly. Flyway owns schema changes. The PRD remains authoritative on scope and behavior.

```mermaid
flowchart LR
    Client[API client / Swagger UI] --> API[REST controllers and DTOs]
    API --> Service[Feature services and fare calculator]
    Service --> Repo[JPA repositories]
    Repo --> DB[(PostgreSQL)]
    Flyway[Flyway migrations] --> DB
```

| Decision | Rationale and boundary |
| --- | --- |
| Java 21, Spring Boot, Maven, Spring Data JPA/Hibernate, PostgreSQL | User-proposed stack; fits existing skeleton and offers familiar local development. |
| Flyway migrations; Hibernate schema validation only | One reproducible schema source, including PostgreSQL-specific constraints. |
| PostgreSQL row locks plus a partial unique index for assigned rides | Atomic transitions and a database backstop for driver exclusivity. No distributed lock or messaging infrastructure. |
| Driver selected automatically on explicit assignment request | PRD MVP; no separate acceptance step. |
| Stored estimated fare in exact decimal | Historical summaries do not change when rates change. |
| No authentication for assessment | Remove the existing Spring Security and security-test dependencies: the project has no application security implementation requiring them. Customer ID is an ownership consistency check, not identity verification; endpoints, history and summary are not protected from impersonation. JWT is outside scope. |
| PostgreSQL Testcontainers for integration tests | Real PostgreSQL tests exercise migrations, constraints and locking with isolated test data. Docker is required for these tests. |
| Springdoc OpenAPI and Swagger UI | Describe and exercise the endpoints; select a Spring Boot 4-compatible springdoc 3.x release and verify dependency resolution. [Springdoc compatibility](https://springdoc.org/index.html). |

The existing `pom.xml` declares Spring Boot 4.1.2, Java 21, JPA, web, PostgreSQL and Security; Flyway, validation, springdoc and Testcontainers still need to be added, and Security removed, during implementation. Verify the chosen versions and artifacts together when implementing; this document does not claim the current project has been built with them.

## 2. Package and folder structure

Use the existing root package `in.strikes.RideSharing` so Spring component scanning includes all modules. Suggested layout; class names are design guidance, not a mandate for extra abstractions:

```text
src/main/java/in/strikes/RideSharing/
  RideSharingApplication.java
  customer/  CustomerController, CustomerService, CustomerRepository, Customer, dto/
  driver/    DriverController, DriverService, DriverRepository, Driver, dto/
  ride/      RideController, RideService, RideRepository, Ride, RideStatus,
             FareCalculator, dto/
  common/    api/ (error response, exception handler), exception/, config/
src/main/resources/
  application.properties
  db/migration/V1__initial_schema.sql
src/test/java/in/strikes/RideSharing/
  customer/ driver/ ride/ integration/
```

`DriverAvailability` belongs with driver. DTOs can be Java records. Feature services may use each other's repositories within this single application; cross-feature changes belong in the ride transaction. Avoid circular service dependencies and return DTOs rather than managed entities.

## 3. Database schema and relationships

One customer has many rides; one driver can have many historical rides and at most one currently assigned ride. No cascading deletion is needed. IDs are positive generated `bigint`; a UUID is the public ride reference. A ride stores its fare and distance as decimals, and its driver foreign key remains after completion or assigned cancellation.

| Table | Columns (all non-null unless noted) |
| --- | --- |
| `customers` | `id bigint` PK; `name varchar(100)`; `email varchar(254)`; `phone varchar(30)` |
| `drivers` | `id bigint` PK; `name varchar(100)`; `email varchar(254)`; `phone varchar(30)`; `vehicle_description varchar(200)`; `vehicle_registration_number varchar(50)`; `availability varchar(16)` |
| `rides` | `id bigint` PK; `reference uuid` unique; `customer_id bigint` FK to customers; `driver_id bigint` nullable FK to drivers; `pickup varchar(500)`; `destination varchar(500)`; `distance_km numeric(8,2)`; `estimated_fare numeric(12,2)`; `status varchar(16)` |

Proposed input bounds: distance `0.01`–`10000.00` km with at most two decimal places; fare rates and base are nonnegative decimals with at most two decimal places, each at most `99999.99`. Validate configuration at startup and validate the calculated amount fits `numeric(12,2)` before saving. These finite bounds are technical defaults, not assessment facts. Positive distance and nonnegative fare are also database checks. Text field limits match the schema and are applied before persistence. For stable email uniqueness normalize by trimming and lowercasing with `Locale.ROOT` before storage; unique indexes are per table. This defines an assessment convention, not universal email semantics.

## 4. Entities and enums

- `Customer`: ID, name, normalized email, phone.
- `Driver`: ID, contact details, vehicle description and registration number, `DriverAvailability { AVAILABLE, BUSY }`.
- `Ride`: internal ID, UUID reference, customer association, nullable driver association, pickup/destination, `BigDecimal` distance and estimated fare, `RideStatus { REQUESTED, ASSIGNED, COMPLETED, CANCELLED }`.

Persist enums as strings, never ordinal positions. Use lazy many-to-one associations; fetch the customer/driver required for a response within the service transaction or via explicit projections/fetch joins. No timestamps, separate vehicle entity, payment entity or driver acceptance state is required. Construct response DTOs inside the transaction; disable Open Session in View so HTTP serialization does not trigger hidden database queries.

## 5. REST API contracts

Base path `/api`; UTF-8 JSON. IDs are JSON integers, references UUID strings, amounts and distance JSON numbers with decimal precision; clients must use decimal types. Responses expose no entity internals. Suggested field limits are §3. All response samples are illustrative. `Location` identifies the created resource only where a retrieval endpoint exists: customer creation; do not promise an unimplemented ride/driver retrieval endpoint.

| Method and path | Request JSON | Success |
| --- | --- | --- |
| `POST /api/customers` | `{ "name": "Asha", "email": "asha@example.com", "phone": "123" }` | `201`, customer `{id,name,email,phone}` and `Location: /api/customers/{id}` |
| `GET /api/customers/{customerId}` | — | `200`, customer DTO |
| `POST /api/drivers` | `{ "name":"Ravi", "email":"ravi@example.com", "phone":"456", "vehicleDescription":"Blue sedan", "vehicleRegistrationNumber":"ABC-123" }` | `201`, driver `{id,name,email,phone,vehicleDescription,vehicleRegistrationNumber,availability}` |
| `POST /api/rides` | `{ "customerId":1, "pickup":"A", "destination":"B", "distanceKm":5.00 }` | `201`, ride DTO |
| `POST /api/rides/{reference}/assign` | no body | `200`, ride DTO |
| `POST /api/rides/{reference}/complete` | no body | `200`, ride DTO |
| `POST /api/rides/{reference}/cancel` | `{ "customerId":1 }` | `200`, ride DTO |
| `GET /api/customers/{customerId}/rides` | — | `200`, JSON array of ride DTOs; `[]` when none |
| `GET /api/rides/summary` | — | `200`, summary DTO |

Ride DTO shape: `{ "reference":"550e8400-e29b-41d4-a716-446655440000", "customerId":1, "pickup":"A", "destination":"B", "distanceKm":5.00, "estimatedFare":100.00, "status":"ASSIGNED", "driver":{ "id":2, "name":"Ravi", "vehicleDescription":"Blue sedan", "vehicleRegistrationNumber":"ABC-123" } }`. `driver` is `null` before assignment or when a requested ride is cancelled; it remains present after completion or cancellation of an assigned ride. Contact details are excluded from ride history because they are not required. Summary: `{ "totalRides":4, "completedRides":1, "cancelledRides":1, "totalRevenue":100.00 }`.

Return `400` for invalid fields, JSON or UUID; `404` for nonexistent customer/ride; `403` for mismatched owner; `409` for duplicate email, illegal state or no available driver. Use one error shape such as `{ "code":"INVALID_STATE", "message":"Ride cannot be completed in REQUESTED status", "fieldErrors":[] }`; field errors contain `{field,message}` entries when relevant. Return a generic `500` for unexpected failures, without internal details. Lock timeouts or database unavailability are transient service failures (e.g. `503`), not falsely reported as no available driver. No authentication or authorization claims are implied by `403`.

## 6. Service and repository responsibilities

| Component | Responsibilities |
| --- | --- |
| Customer service/repository | Normalize and validate registration, save, find by ID; database uniqueness resolves concurrent duplicates. |
| Driver service/repository | Register as available; find and lock an available driver for assignment, and lock a known driver for release. |
| Ride service/repository | Request, assign, complete, cancel, history and summary; state validation and transaction boundaries; lookup and row-lock by reference, history fetch, aggregate query. |
| Fare calculator | Validate/use configured base and per-km rate and compute a rounded decimal amount without persistence or HTTP concerns. |

Repositories use Spring Data JPA for ordinary operations. For locking, explicitly use `PESSIMISTIC_WRITE` or a PostgreSQL-native locking query, verifying generated SQL in integration tests. History fetches driver details in one query or a bounded fetch strategy; summary uses one SQL aggregate query with conditional counts and `COALESCE` for zero revenue. One statement gives a consistent statement snapshot under PostgreSQL `READ COMMITTED`. Avoid loading all rides to compute summary.

## 7. Lifecycle and transaction management

Allowed transitions are `REQUESTED → ASSIGNED`, `REQUESTED → CANCELLED`, `ASSIGNED → COMPLETED`, and `ASSIGNED → CANCELLED`. Each write operation is a service-level transaction; all state checks occur after the ride row is locked. `REQUESTED` has no driver; `ASSIGNED` has exactly one; `COMPLETED` retains its driver; `CANCELLED` may have one if previously assigned. Terminal states cannot change. State changes and availability updates commit or roll back together. On cancellation check customer existence and ownership without claiming authentication; then enforce allowed state. A failed validation or conflict leaves no changes.

Ride creation and driver assignment are separate API operations and separate transactions. Creating a ride never selects or reserves a driver; an explicit later assignment request starts the assignment algorithm.

Use PostgreSQL `READ COMMITTED` and a consistent lock order: **ride row first, then driver row**. The request creation transaction verifies the customer and saves the calculated fare and generated UUID; on a UUID uniqueness collision roll back and retry the complete creation in a new transaction with a fresh UUID, with a small bounded retry count. Duplicate email checks are advisory; translate the specific database unique violation after rollback. Do not continue using a transaction after a database constraint failure. Translate unexpected or unmapped integrity errors as server errors, not duplicate emails.

### Assignment algorithm

1. Begin a transaction, acquire an exclusive row lock on the ride by UUID, and re-check `REQUESTED`. If absent return 404; if not requested return 409.
2. Select the lowest-ID `AVAILABLE` driver using `ORDER BY id LIMIT 1 FOR UPDATE` **without** `SKIP LOCKED`. Wait for a competing transaction when necessary; under `READ COMMITTED` PostgreSQL rechecks the updated row's predicate after waiting. If no driver is found, return no-driver conflict and leave the ride unchanged. A separate assignment request can retry later; a lock timeout is a transient failure, not proof no driver exists.
3. With the driver locked and confirmed available, set driver `BUSY`, set ride driver and `ASSIGNED`, then commit together. A partial unique index on `rides(driver_id) WHERE status = 'ASSIGNED'` is a second line of defense. If it rejects an assignment, roll back the entire transaction and translate the conflict outside it.

This locks one driver per assignment and serializes competing changes on the same ride. Avoid `SKIP LOCKED`: a temporarily locked but ultimately available driver must not be misreported as unavailable. PostgreSQL documents both [row locking](https://www.postgresql.org/docs/current/sql-select.html) and [read-committed rechecking](https://www.postgresql.org/docs/current/transaction-iso.html). The partial index protects the one-active-ride invariant even if application checks race; it does not alone enforce that `availability` matches ride status, which the transactional service maintains.

### Completion and cancellation

Lock the ride, re-check status and, for cancellation, ownership. For an assigned ride, lock its associated driver second; update the terminal ride status and driver to `AVAILABLE` in the same transaction. Requested cancellation changes only the ride. Retain the driver reference for history. Concurrent completion, cancellation, or assignment of the same ride waits on its row and rechecks state after the winner commits; the loser returns a conflict. Never release a driver based on a stale terminal ride. A consistent lock order prevents a cycle among these operations; lock timeouts/deadlocks still require rollback and a safe transient response. No automatic retry is required for state-changing requests.

## 8. Database constraints and indexes

- Primary keys and foreign keys are enforced; `rides.reference` has a unique constraint. Foreign keys default to restrictive deletion; no deletion API is in scope.
- Unique `customers.email` and `drivers.email` after application normalization. Add database checks for trimmed, lowercased email storage so direct writes cannot bypass the convention; database and Java normalization should be verified for the accepted character set. Email syntax remains application validation.
- Checks restrict availability and ride status to their enum values; distance is `> 0` and `<= 10000.00`, fare is `>= 0`; requested rides have no driver, assigned/completed rides have one, cancelled rides may have either. Required text columns are non-null and nonblank.
- Unique partial index on `rides(driver_id)` with predicate `status = 'ASSIGNED'`; PostgreSQL explicitly supports uniqueness over a subset of rows ([partial indexes](https://www.postgresql.org/docs/current/indexes-partial.html)). A driver may therefore appear on multiple terminal rides.
- Index `rides(customer_id, id)` for history and `drivers(availability, id)` for selection. PK and unique constraints already create indexes; do not add duplicate indexes. Summary aggregates the small assessment dataset without a speculative reporting index.
- The database cannot enforce cross-table availability equivalence with these checks alone. All writes to these fields must use the service transaction; document this boundary and test it.

## 9. Validation, errors, and fare

Use Jakarta Bean Validation on request DTOs: required/nonblank fields, email syntax and field lengths, positive bounded distance with at most two fractional digits, and required positive customer IDs. Reject excess precision rather than silently round distance. Normalize email before uniqueness checks. Central exception handling maps validation, parsing, resource not found, owner mismatch and state conflicts to §5's stable error contract; do not include stack traces. Distinguish known constraint names from unrelated integrity errors.

Bind fixed `base-fare` and `per-km-rate` to validated configuration as `BigDecimal`. Calculate `base + distance × rate`, then round **once** to scale 2 with `HALF_UP`, checking range before persistence. Store the result on the ride. With illustrative base `50.00`, rate `10.00`, distance `5.00`, the result is `100.00`. A single configured currency convention is documented, not converted; no currency value is invented. Summary sums only stored fares of `COMPLETED` rides, never recomputes them or interprets them as payment.

## 10. Testing strategy

- JUnit 5/Mockito unit tests: fare arithmetic and bounds, legal and illegal lifecycle actions, ownership and error mapping where useful. Mocks alone cannot establish locking correctness.
- HTTP/controller tests: JSON validation, error structure and status mapping, all eight API capabilities, unknown resources, duplicate email, owner mismatch and no driver.
- PostgreSQL Testcontainers integration tests using actual Flyway migrations: constraints, case-normalized duplicate email, history with/without a driver, empty and mixed summaries, retained historical fare after a configuration change, and rollback on failure.
- Real concurrent transactions with independent connections and synchronization barriers: two requested rides competing for one driver; two assignments for one ride; completion versus cancellation; cancellation versus assignment. Assert final DB state and responses, no more than one assigned ride per driver, correct availability, and no stale release. Tests must not share a wrapping test transaction that hides commits; use bounded waits and clean isolated data.
- Verify direct insertion of two `ASSIGNED` rides for one driver fails at the partial unique index; verify multiple terminal rides for that driver succeed. Exercise a database lock timeout as a transient error. Run the full suite with Docker available and document how to run PostgreSQL-dependent tests.

## 11. Configuration and local environment

Java 21, Maven wrapper and PostgreSQL are required for local application startup; Docker is required for the Testcontainers integration suite. Configure datasource URL, username and password with environment variables such as `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`; do not commit real credentials. Use `FARE_BASE` and `FARE_PER_KM` for the illustrative configured fares. Keep configuration values decimal and validate at startup. A local PostgreSQL database and user must be created before startup; Flyway applies versioned migrations once, and Hibernate validates mappings (`ddl-auto=validate`), with Open Session in View disabled. Fail startup if migrations, DB connection or fare configuration fail.

Use the existing Maven wrapper to run tests and start the app after implementation. Add compatible Spring Boot validation, Flyway core and PostgreSQL database support, springdoc Web MVC UI, and PostgreSQL Testcontainers dependencies; use the Boot dependency management where applicable and check actual artifact compatibility. Remove the unused Spring Security and security-test dependencies. Swagger and OpenAPI routes should be documented in the eventual README and verified in the selected springdoc release. No secrets, production deployment or external integrations are required.

## 12. PRD traceability

| PRD | Architectural coverage |
| --- | --- |
| FR-01 / FR-02 | Customer/driver endpoints, services, unique email constraints and driver availability (§3–6, §8). |
| FR-03 | Ride creation, customer reference, distance and fare (§3–5, §9). |
| FR-04 | Automatic assignment, no-driver response, transaction and uniqueness backstop (§5, §7–8). |
| FR-05 / FR-06 | Locked lifecycle transitions and atomic driver release; ownership limitation (§5, §7). |
| FR-07 | History endpoint with optional retained driver information (§5–6). |
| FR-08 | Single aggregate over stored completed fares (§5–6, §9). |
| All business rules and assessment constraints | Schema checks, lifecycle and concurrency tests (§7–10); no separate acceptance or unnecessary features. |

## 13. Risks and trade-offs

The redundant driver availability and ride status require disciplined transactional writes; the partial index alone does not synchronize the two. Blocking locks prioritize accurate availability over maximum throughput and are appropriate for this small assessment. Single-statement reporting is consistent for its snapshot, not a guarantee that no ride changes immediately afterward. The supplied customer ID does not prove identity and public reporting is unprotected; this is the PRD's explicit assessment limitation. PostgreSQL-specific locking and partial indexes require PostgreSQL integration tests rather than an in-memory substitute.

## 14. Validation criteria

Validate the actual framework dependencies, migrations and concurrency behavior during implementation; this document itself is a design, not proof that the system works. Tests must verify schema checks allow cancelled rides with or without a historical driver, APIs work without login, and the Testcontainers suite exercises the transaction and lock order.

## 15. Open technical decisions

**Currency and exact fare values:** The PRD leaves these unspecified; illustrative defaults are configuration only. Revisit if the assessment provides values.
